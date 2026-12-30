package org.opencommerce.identity.service;

import java.sql.SQLException;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.hibernate.exception.ConstraintViolationException;
import org.opencommerce.identity.AdminAccessPolicy;
import org.opencommerce.identity.AdminAuditLog;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.dto.AdminUserDetailResponse;
import org.opencommerce.identity.dto.AdminUserPageResponse;
import org.opencommerce.identity.dto.CreateAdminUserRequest;
import org.opencommerce.identity.dto.UpdateAdminUserRequest;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.mapper.AdminUserMapper;
import org.opencommerce.identity.repository.AdminUserQueries;
import org.opencommerce.identity.repository.AdminUserQueries.TargetState;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.error.ConflictException;
import org.opencommerce.shared.error.NotFoundException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@ConditionalOnWebApplication(type = Type.SERVLET)
@Service
public class AdminUserManagementService {

    private static final String EMAIL_UNIQUE_CONSTRAINT = "admin_user_email_uk";
    private static final String PG_UNIQUE_VIOLATION_SQLSTATE = "23505";

    private final AdminUserRepository adminUserRepository;
    private final AdminUserQueries adminUserQueries;
    private final AdminUserMapper adminUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final AdminAuditLog adminAuditLog;
    private final AdminSessionInvalidator sessionInvalidator;

    public AdminUserManagementService(AdminUserRepository adminUserRepository, AdminUserQueries adminUserQueries,
            AdminUserMapper adminUserMapper, PasswordEncoder passwordEncoder, AdminAuditLog adminAuditLog,
            AdminSessionInvalidator sessionInvalidator) {
        this.adminUserRepository = adminUserRepository;
        this.adminUserQueries = adminUserQueries;
        this.adminUserMapper = adminUserMapper;
        this.passwordEncoder = passwordEncoder;
        this.adminAuditLog = adminAuditLog;
        this.sessionInvalidator = sessionInvalidator;
    }

    @Transactional(readOnly = true)
    public AdminUserPageResponse search(AdminRole roleFilter, Boolean activeFilter, int page, int size) {
        AdminUser actor = currentActor();
        Set<AdminRole> roles;
        if (roleFilter != null) {
            requireCanManageRole(actor, roleFilter);
            roles = Set.of(roleFilter);
        } else {
            roles = actor.getRole().manageableRoles();
        }
        long totalItems = adminUserQueries.count(roles, activeFilter);
        if (totalItems == 0) {
            return new AdminUserPageResponse(List.of(), page, size, 0, 0);
        }
        int totalPages = (int) ((totalItems + size - 1) / size);
        List<UUID> ids = adminUserQueries.searchIds(roles, activeFilter, (long) page * size, size);
        if (ids.isEmpty()) {
            return new AdminUserPageResponse(List.of(), page, size, totalItems, totalPages);
        }
        Map<UUID, AdminUser> byId = adminUserRepository.findAllWithModulesByIdIn(ids).stream()
                .collect(Collectors.toMap(AdminUser::getId, Function.identity()));
        List<AdminUserDetailResponse> items = ids.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .map(adminUserMapper::toDetailResponse)
                .toList();
        return new AdminUserPageResponse(items, page, size, totalItems, totalPages);
    }

    @Transactional(readOnly = true)
    public AdminUserDetailResponse get(UUID id) {
        AdminUser actor = currentActor();
        AdminUser target = adminUserRepository.findWithModulesById(id).orElseThrow(AdminUserManagementService::notFound);
        requireCanManageRole(actor, target.getRole());
        return adminUserMapper.toDetailResponse(target);
    }

    @Transactional
    public AdminUserDetailResponse create(CreateAdminUserRequest request) {
        AdminUser actor = currentActor();
        Set<AdminModule> requestedModules = request.modules() == null ? Set.of() : Set.copyOf(request.modules());
        if (!AdminAccessPolicy.canAssign(actor.getRole(), actor.effectiveModules(), request.role(), requestedModules)) {
            throw new AccessDeniedException("Access denied");
        }
        String normalizedEmail = AdminUser.normalizeEmail(request.email());
        if (adminUserRepository.existsByEmail(normalizedEmail)) {
            throw duplicateEmail();
        }
        AdminUser created = new AdminUser(request.name(), normalizedEmail,
                passwordEncoder.encode(request.password()), request.role(), requestedModules);
        try {
            adminUserRepository.saveAndFlush(created);
        } catch (DataIntegrityViolationException conflict) {
            if (isDuplicateEmailViolation(conflict)) {
                throw duplicateEmail();
            }
            throw conflict;
        }
        adminAuditLog.record(AuditLogService.ADMIN_USER_CREATED, AuditLogService.ADMIN_USER_ENTITY,
                created.getId(), null, snapshot(created));
        return adminUserMapper.toDetailResponse(created);
    }

    @Transactional
    public AdminUserDetailResponse update(UUID id, UpdateAdminUserRequest request) {
        AdminUser actor = currentActor();
        TargetState peeked = adminUserQueries.findStateById(id).orElseThrow(AdminUserManagementService::notFound);
        requireCanManageRole(actor, peeked.role());
        requireCanManageRole(actor, request.role());

        Set<AdminModule> requestedModules = request.modules() == null ? Set.of() : Set.copyOf(request.modules());
        boolean demotingActiveAdmin = peeked.role() == AdminRole.ADMIN && peeked.active()
                && request.role() != AdminRole.ADMIN;

        if (actor.getId().equals(id) && (peeked.role() != request.role())) {
            throw new BusinessException("cannot-change-own-access",
                    "You cannot change your own role or modules");
        }

        AdminUser target;
        if (demotingActiveAdmin) {
            List<AdminUser> activeAdmins = adminUserQueries.lockActiveAdmins();
            target = findLockedActiveAdmin(activeAdmins, id, "Cannot change the role of the last active admin");
            if (target == null) {
                adminUserQueries.lockById(id).orElseThrow(AdminUserManagementService::notFound);
                throw concurrentModification();
            }
        } else {
            target = adminUserQueries.lockById(id).orElseThrow(AdminUserManagementService::notFound);
            requireCanManageRole(actor, target.getRole());
            if (target.getRole() == AdminRole.ADMIN && target.isActive() && request.role() != AdminRole.ADMIN) {
                throw concurrentModification();
            }
        }

        if (!canModifyModules(actor, request.role(), target.getGrantedModules(), requestedModules)) {
            throw new AccessDeniedException("Access denied");
        }

        Set<AdminModule> nextStoredModules = AdminAccessPolicy.resolveStoredModules(request.role(), requestedModules);
        boolean nameChanged = !target.getName().equals(request.name());
        boolean roleChanged = target.getRole() != request.role();
        boolean modulesChanged = !target.getGrantedModules().equals(nextStoredModules);

        if (actor.getId().equals(target.getId()) && (roleChanged || modulesChanged)) {
            throw new BusinessException("cannot-change-own-access",
                    "You cannot change your own role or modules");
        }
        if (!nameChanged && !roleChanged && !modulesChanged) {
            return adminUserMapper.toDetailResponse(target);
        }

        Map<String, Object> before = snapshot(target);
        target.rename(request.name());
        target.changeAccess(request.role(), requestedModules);
        adminUserRepository.saveAndFlush(target);
        adminAuditLog.record(AuditLogService.ADMIN_USER_UPDATED, AuditLogService.ADMIN_USER_ENTITY,
                target.getId(), before, snapshot(target));
        if (roleChanged || modulesChanged) {
            sessionInvalidator.invalidateSessionsFor(target.getEmail());
        }
        return adminUserMapper.toDetailResponse(target);
    }

    @Transactional
    public AdminUserDetailResponse deactivate(UUID id) {
        AdminUser actor = currentActor();
        TargetState peeked = adminUserQueries.findStateById(id).orElseThrow(AdminUserManagementService::notFound);
        requireCanManageRole(actor, peeked.role());
        if (actor.getId().equals(id)) {
            throw new BusinessException("cannot-deactivate-self", "You cannot deactivate your own account");
        }

        AdminUser target;
        if (peeked.role() == AdminRole.ADMIN && peeked.active()) {
            List<AdminUser> activeAdmins = adminUserQueries.lockActiveAdmins();
            target = findLockedActiveAdmin(activeAdmins, id, "Cannot deactivate the last active admin");
            if (target == null) {
                AdminUser reloaded = adminUserQueries.lockById(id).orElseThrow(AdminUserManagementService::notFound);
                requireCanManageRole(actor, reloaded.getRole());
                if (!reloaded.isActive()) {
                    return adminUserMapper.toDetailResponse(reloaded);
                }
                throw concurrentModification();
            }
        } else {
            target = adminUserQueries.lockById(id).orElseThrow(AdminUserManagementService::notFound);
            requireCanManageRole(actor, target.getRole());
            if (!target.isActive()) {
                return adminUserMapper.toDetailResponse(target);
            }
            if (target.getRole() == AdminRole.ADMIN) {
                throw concurrentModification();
            }
        }

        Map<String, Object> before = snapshot(target);
        target.deactivate();
        adminUserRepository.saveAndFlush(target);
        adminAuditLog.record(AuditLogService.ADMIN_USER_DEACTIVATED, AuditLogService.ADMIN_USER_ENTITY,
                target.getId(), before, snapshot(target));
        sessionInvalidator.invalidateSessionsFor(target.getEmail());
        return adminUserMapper.toDetailResponse(target);
    }

    @Transactional
    public AdminUserDetailResponse activate(UUID id) {
        AdminUser actor = currentActor();
        AdminUser target = adminUserQueries.lockById(id).orElseThrow(AdminUserManagementService::notFound);
        requireCanManageRole(actor, target.getRole());
        if (target.isActive()) {
            return adminUserMapper.toDetailResponse(target);
        }

        Map<String, Object> before = snapshot(target);
        target.activate();
        adminUserRepository.saveAndFlush(target);
        adminAuditLog.record(AuditLogService.ADMIN_USER_ACTIVATED, AuditLogService.ADMIN_USER_ENTITY,
                target.getId(), before, snapshot(target));
        return adminUserMapper.toDetailResponse(target);
    }

    @Transactional
    public AdminUserDetailResponse resetTwoFactor(UUID id) {
        AdminUser actor = currentActor();
        AdminUser target = adminUserQueries.lockById(id).orElseThrow(AdminUserManagementService::notFound);
        requireCanManageRole(actor, target.getRole());
        if (actor.getId().equals(target.getId())) {
            throw new BusinessException("cannot-reset-own-2fa",
                    "You cannot reset your own two-factor authentication");
        }
        if (!target.isTwoFactorEnabled()) {
            throw new BusinessException("two-factor-not-enabled",
                    "Two-factor authentication is not enabled for this user");
        }

        Map<String, Object> before = snapshot(target);
        target.resetTwoFactor();
        adminUserRepository.saveAndFlush(target);
        adminAuditLog.record(AuditLogService.ADMIN_USER_2FA_RESET, AuditLogService.ADMIN_USER_ENTITY,
                target.getId(), before, snapshot(target));
        sessionInvalidator.invalidateSessionsFor(target.getEmail());
        return adminUserMapper.toDetailResponse(target);
    }

    private static AdminUser findLockedActiveAdmin(List<AdminUser> activeAdmins, UUID targetId,
            String lastAdminMessage) {
        AdminUser target = null;
        boolean hasOtherActiveAdmin = false;
        for (AdminUser admin : activeAdmins) {
            if (admin.getId().equals(targetId)) {
                target = admin;
            } else {
                hasOtherActiveAdmin = true;
            }
        }
        if (target != null && !hasOtherActiveAdmin) {
            throw new BusinessException("last-active-admin", lastAdminMessage);
        }
        return target;
    }

    private static boolean canModifyModules(AdminUser actor, AdminRole targetRole,
            Set<AdminModule> currentStoredModules, Set<AdminModule> requestedModules) {
        if (targetRole.hasAllModules()) {
            return requestedModules.isEmpty();
        }
        Set<AdminModule> actorModules = actor.effectiveModules();
        Set<AdminModule> added = EnumSet.noneOf(AdminModule.class);
        for (AdminModule module : requestedModules) {
            if (!currentStoredModules.contains(module)) {
                added.add(module);
            }
        }
        Set<AdminModule> removed = EnumSet.noneOf(AdminModule.class);
        for (AdminModule module : currentStoredModules) {
            if (!requestedModules.contains(module)) {
                removed.add(module);
            }
        }
        return AdminAccessPolicy.canGrantModules(actorModules, added)
                && AdminAccessPolicy.canGrantModules(actorModules, removed);
    }

    private static boolean isDuplicateEmailViolation(DataIntegrityViolationException ex) {
        Throwable cause = ex;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException cve
                    && EMAIL_UNIQUE_CONSTRAINT.equalsIgnoreCase(cve.getConstraintName())) {
                return true;
            }
            if (cause instanceof SQLException sqlEx && PG_UNIQUE_VIOLATION_SQLSTATE.equals(sqlEx.getSQLState())) {
                String message = sqlEx.getMessage();
                if (message != null && message.toLowerCase(Locale.ROOT).contains(EMAIL_UNIQUE_CONSTRAINT)) {
                    return true;
                }
            }
            cause = cause.getCause();
        }
        return false;
    }

    private AdminUser currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Access denied");
        }
        AdminUser actor = adminUserRepository.findByEmail(AdminUser.normalizeEmail(authentication.getName()))
                .orElseThrow(() -> new AccessDeniedException("Access denied"));
        if (!actor.isActive() || !actor.getRole().canManageUsers()) {
            throw new AccessDeniedException("Access denied");
        }
        return actor;
    }

    private static void requireCanManageRole(AdminUser actor, AdminRole targetRole) {
        if (!AdminAccessPolicy.canManageRole(actor.getRole(), targetRole)) {
            throw new AccessDeniedException("Access denied");
        }
    }

    private static NotFoundException notFound() {
        return new NotFoundException("admin-user-not-found", "Admin user not found");
    }

    private static BusinessException duplicateEmail() {
        return new BusinessException("admin-user-email-duplicate",
                "An admin user with this email already exists");
    }

    private static ConflictException concurrentModification() {
        return new ConflictException("concurrent-modification",
                "The admin user was modified concurrently. Refresh and try again.");
    }

    private static Map<String, Object> snapshot(AdminUser user) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("name", user.getName());
        state.put("email", user.getEmail());
        state.put("role", user.getRole().name());
        state.put("modules", user.effectiveModulesSorted().stream().map(Enum::name).toList());
        state.put("active", user.isActive());
        state.put("twoFactorEnabled", user.isTwoFactorEnabled());
        return state;
    }
}
