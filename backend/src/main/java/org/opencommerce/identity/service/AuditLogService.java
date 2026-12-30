package org.opencommerce.identity.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.opencommerce.identity.AdminAuditLog;
import org.opencommerce.identity.dto.AuditLogPageResponse;
import org.opencommerce.identity.dto.AuditLogSearch;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.entity.AuditLogEntry;
import org.opencommerce.identity.mapper.AuditLogEntryMapper;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.identity.repository.AuditLogEntryRepository;
import org.opencommerce.identity.repository.AuditLogQueries;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService implements AdminAuditLog {

    public static final String ADMIN_USER_ENTITY = "AdminUser";
    public static final String ADMIN_LOGIN = "ADMIN_LOGIN";
    public static final String ADMIN_LOGOUT = "ADMIN_LOGOUT";
    public static final String ADMIN_2FA_ENROLLED = "ADMIN_2FA_ENROLLED";
    public static final String ADMIN_2FA_RECOVERY_CODE_USED = "ADMIN_2FA_RECOVERY_CODE_USED";
    public static final String ADMIN_USER_CREATED = "ADMIN_USER_CREATED";
    public static final String ADMIN_USER_UPDATED = "ADMIN_USER_UPDATED";
    public static final String ADMIN_USER_DEACTIVATED = "ADMIN_USER_DEACTIVATED";
    public static final String ADMIN_USER_ACTIVATED = "ADMIN_USER_ACTIVATED";
    public static final String ADMIN_USER_2FA_RESET = "ADMIN_USER_2FA_RESET";

    private final AuditLogEntryRepository auditLogEntryRepository;
    private final AuditLogQueries auditLogQueries;
    private final AdminUserRepository adminUserRepository;
    private final AuditLogEntryMapper auditLogEntryMapper;

    public AuditLogService(AuditLogEntryRepository auditLogEntryRepository, AuditLogQueries auditLogQueries,
            AdminUserRepository adminUserRepository, AuditLogEntryMapper auditLogEntryMapper) {
        this.auditLogEntryRepository = auditLogEntryRepository;
        this.auditLogQueries = auditLogQueries;
        this.adminUserRepository = adminUserRepository;
        this.auditLogEntryMapper = auditLogEntryMapper;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String action, String entityType, UUID entityId, Map<String, ?> before,
            Map<String, ?> after) {
        save(signedInAdmin(), action, entityType, entityId, before, after);
    }

    @Transactional
    public void recordAuthentication(String email, String action) {
        recordAuthenticationEvent(email, action, null);
    }

    @Transactional
    public void recordAuthenticationEvent(String email, String action, Map<String, ?> after) {
        AdminUser adminUser = adminUserRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("Authenticated admin not found"));
        save(adminUser, action, ADMIN_USER_ENTITY, adminUser.getId(), null, after);
    }

    @Transactional(readOnly = true)
    public AuditLogPageResponse search(AuditLogSearch search, int page, int size) {
        long totalItems = auditLogQueries.count(search);
        if (totalItems == 0) {
            return new AuditLogPageResponse(List.of(), page, size, 0, 0);
        }
        var items = auditLogQueries.search(search, (long) page * size, size).stream()
                .map(auditLogEntryMapper::toResponse)
                .toList();
        int totalPages = (int) ((totalItems + size - 1) / size);
        return new AuditLogPageResponse(items, page, size, totalItems, totalPages);
    }

    private void save(AdminUser adminUser, String action, String entityType, UUID entityId, Map<String, ?> before,
            Map<String, ?> after) {
        auditLogEntryRepository.save(new AuditLogEntry(adminUser, action, entityType, entityId,
                auditLogEntryMapper.toJson(before), auditLogEntryMapper.toJson(after)));
    }

    private AdminUser signedInAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            throw new IllegalStateException("Admin writes can only be audited with a signed-in admin");
        }
        return adminUserRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalStateException("Signed-in admin not found"));
    }
}
