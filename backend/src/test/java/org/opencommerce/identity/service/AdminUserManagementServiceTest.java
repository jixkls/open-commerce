package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.opencommerce.identity.AdminAuditLog;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.dto.AdminUserDetailResponse;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AdminUserManagementServiceTest {

    @Mock
    AdminUserRepository adminUserRepository;

    @Mock
    AdminUserQueries adminUserQueries;

    @Mock
    AdminUserMapper adminUserMapper;

    @Mock
    PasswordEncoder passwordEncoder;

    @Mock
    AdminAuditLog adminAuditLog;

    @Mock
    AdminSessionInvalidator sessionInvalidator;

    @InjectMocks
    AdminUserManagementService service;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createNormalizesEmailEncodesPasswordAndRedactsSecretsInAuditAndToString() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        signInAs(admin);
        CreateAdminUserRequest request = new CreateAdminUserRequest(
                "  Ana Operadora ", "  ANA@Example.COM ", "super-secret-password",
                AdminRole.OPERATOR, Set.of(AdminModule.ORDERS, AdminModule.CATALOG));

        assertThat(request.toString()).doesNotContain("super-secret-password");
        when(adminUserRepository.existsByEmail("ana@example.com")).thenReturn(false);
        when(passwordEncoder.encode("super-secret-password")).thenReturn("$argon2id$encoded");
        when(adminUserRepository.saveAndFlush(any(AdminUser.class))).thenAnswer(invocation -> {
            AdminUser saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
            return saved;
        });
        when(adminUserMapper.toDetailResponse(any(AdminUser.class)))
                .thenAnswer(invocation -> toDetail(invocation.getArgument(0)));

        AdminUserDetailResponse created = service.create(request);

        assertThat(created.email()).isEqualTo("ana@example.com");
        assertThat(created.name()).isEqualTo("Ana Operadora");
        assertThat(created.modules()).containsExactly(AdminModule.CATALOG, AdminModule.ORDERS);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> afterCaptor = ArgumentCaptor.forClass(Map.class);
        verify(adminAuditLog).record(eq(AuditLogService.ADMIN_USER_CREATED), eq(AuditLogService.ADMIN_USER_ENTITY),
                eq(created.id()), isNull(), afterCaptor.capture());
        assertSnapshotSafe(afterCaptor.getValue(), "super-secret-password");
        assertThat(afterCaptor.getValue())
                .containsEntry("name", "Ana Operadora")
                .containsEntry("email", "ana@example.com")
                .containsEntry("role", "OPERATOR")
                .containsEntry("active", true)
                .containsEntry("twoFactorEnabled", false);
        verifyNoInteractions(sessionInvalidator);
    }

    @Test
    void createTranslatesOnlyEmailUniqueConstraintViolationAndRethrowsOthers() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        signInAs(admin);
        when(adminUserRepository.existsByEmail("dup@example.com")).thenReturn(false);
        when(passwordEncoder.encode(any())).thenReturn("$argon2id$encoded");

        ConstraintViolationException emailUnique = new ConstraintViolationException(
                "duplicate", new SQLException("duplicate key violates admin_user_email_uk", "23505"),
                "admin_user_email_uk");
        when(adminUserRepository.saveAndFlush(any(AdminUser.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate", emailUnique));

        assertThatThrownBy(() -> service.create(new CreateAdminUserRequest(
                "Dup", "dup@example.com", "strong-password-123", AdminRole.OPERATOR, Set.of())))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("admin-user-email-duplicate");

        DataIntegrityViolationException otherViolation = new DataIntegrityViolationException(
                "check constraint", new SQLException("check failed", "23514"));
        when(adminUserRepository.saveAndFlush(any(AdminUser.class))).thenThrow(otherViolation);

        assertThatThrownBy(() -> service.create(new CreateAdminUserRequest(
                "Dup", "dup@example.com", "strong-password-123", AdminRole.OPERATOR, Set.of())))
                .isSameAs(otherViolation);
    }

    @Test
    void createRejectsExistingEmailBeforeEncoding() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        signInAs(admin);
        when(adminUserRepository.existsByEmail("dup@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateAdminUserRequest(
                "Dup", "DUP@example.com", "strong-password-123", AdminRole.OPERATOR, Set.of())))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("admin-user-email-duplicate");
        verifyNoInteractions(adminAuditLog, passwordEncoder, sessionInvalidator);
    }

    @Test
    void managerCannotCreateManagerOrAdminOrGrantUnheldModules() {
        AdminUser manager = userWithId("Manager", "manager@example.com", AdminRole.MANAGER,
                Set.of(AdminModule.CATALOG));
        signInAs(manager);

        assertThatThrownBy(() -> service.create(new CreateAdminUserRequest(
                "Other", "other@example.com", "strong-password-123", AdminRole.MANAGER, Set.of(AdminModule.CATALOG))))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.create(new CreateAdminUserRequest(
                "Top", "top@example.com", "strong-password-123", AdminRole.ADMIN, Set.of())))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.create(new CreateAdminUserRequest(
                "Op", "op@example.com", "strong-password-123", AdminRole.OPERATOR, Set.of(AdminModule.ORDERS))))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void adminCannotAssignExplicitModulesToAdmin() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        AdminUser otherAdmin = userWithId("Other", "other@example.com", AdminRole.ADMIN, Set.of());
        signInAs(admin);
        when(adminUserQueries.findStateById(otherAdmin.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.ADMIN, true)));
        when(adminUserQueries.lockById(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));

        assertThatThrownBy(() -> service.create(new CreateAdminUserRequest(
                "New", "new@example.com", "strong-password-123", AdminRole.ADMIN, Set.of(AdminModule.CATALOG))))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.update(otherAdmin.getId(), new UpdateAdminUserRequest(
                "Other", AdminRole.ADMIN, Set.of(AdminModule.CATALOG))))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void managerSearchFiltersToOperatorsAndRejectsExplicitHigherRoleFilter() {
        AdminUser manager = userWithId("Manager", "manager@example.com", AdminRole.MANAGER,
                Set.of(AdminModule.CATALOG));
        AdminUser operator = userWithId("Op", "op@example.com", AdminRole.OPERATOR, Set.of(AdminModule.CATALOG));
        signInAs(manager);

        when(adminUserQueries.count(Set.of(AdminRole.OPERATOR), null)).thenReturn(1L);
        when(adminUserQueries.searchIds(Set.of(AdminRole.OPERATOR), null, 0L, 20))
                .thenReturn(List.of(operator.getId()));
        when(adminUserRepository.findAllWithModulesByIdIn(List.of(operator.getId())))
                .thenReturn(List.of(operator));
        when(adminUserMapper.toDetailResponse(operator)).thenReturn(toDetail(operator));

        var result = service.search(null, null, 0, 20);
        assertThat(result.items()).extracting(AdminUserDetailResponse::email).containsExactly("op@example.com");

        assertThatThrownBy(() -> service.search(AdminRole.ADMIN, null, 0, 20))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.search(AdminRole.MANAGER, null, 0, 20))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void managerCannotReadOrManageAdminOrOtherManager() {
        AdminUser manager = userWithId("Manager", "manager@example.com", AdminRole.MANAGER,
                Set.of(AdminModule.CATALOG));
        AdminUser otherManager = userWithId("Other", "other@example.com", AdminRole.MANAGER,
                Set.of(AdminModule.CATALOG));
        signInAs(manager);
        when(adminUserRepository.findWithModulesById(otherManager.getId())).thenReturn(Optional.of(otherManager));
        when(adminUserQueries.findStateById(otherManager.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.MANAGER, true)));
        when(adminUserQueries.lockById(otherManager.getId())).thenReturn(Optional.of(otherManager));

        assertThatThrownBy(() -> service.get(otherManager.getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.deactivate(otherManager.getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.activate(otherManager.getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.resetTwoFactor(otherManager.getId())).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void managerPreservesUnheldModulesAndRejectsAddingOrRemovingThem() {
        AdminUser manager = userWithId("Manager", "manager@example.com", AdminRole.MANAGER,
                Set.of(AdminModule.CATALOG, AdminModule.ORDERS));
        AdminUser operator = userWithId("Op", "op@example.com", AdminRole.OPERATOR,
                Set.of(AdminModule.CATALOG, AdminModule.COUPONS));
        signInAs(manager);
        when(adminUserQueries.findStateById(operator.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.OPERATOR, true)));
        when(adminUserQueries.lockById(operator.getId())).thenReturn(Optional.of(operator));
        when(adminUserMapper.toDetailResponse(operator)).thenAnswer(invocation -> toDetail(invocation.getArgument(0)));

        assertThatThrownBy(() -> service.update(operator.getId(), new UpdateAdminUserRequest(
                "Op", AdminRole.OPERATOR, Set.of(AdminModule.CATALOG))))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.update(operator.getId(), new UpdateAdminUserRequest(
                "Op", AdminRole.OPERATOR, Set.of(AdminModule.CATALOG, AdminModule.COUPONS, AdminModule.AUDIT))))
                .isInstanceOf(AccessDeniedException.class);
        verify(adminUserRepository, never()).saveAndFlush(any());

        AdminUserDetailResponse updated = service.update(operator.getId(), new UpdateAdminUserRequest(
                "Op Renamed", AdminRole.OPERATOR,
                Set.of(AdminModule.CATALOG, AdminModule.COUPONS, AdminModule.ORDERS)));

        assertThat(updated.name()).isEqualTo("Op Renamed");
        assertThat(updated.modules())
                .containsExactlyInAnyOrder(AdminModule.CATALOG, AdminModule.COUPONS, AdminModule.ORDERS);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> beforeCaptor = ArgumentCaptor.forClass(Map.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> afterCaptor = ArgumentCaptor.forClass(Map.class);
        verify(adminAuditLog).record(eq(AuditLogService.ADMIN_USER_UPDATED), eq(AuditLogService.ADMIN_USER_ENTITY),
                eq(operator.getId()), beforeCaptor.capture(), afterCaptor.capture());
        assertSnapshotSafe(beforeCaptor.getValue(), null);
        assertSnapshotSafe(afterCaptor.getValue(), null);
        assertThat(beforeCaptor.getValue()).containsEntry("name", "Op");
        assertThat(afterCaptor.getValue()).containsEntry("name", "Op Renamed");
        verify(sessionInvalidator).invalidateSessionsFor("op@example.com");
    }

    @Test
    void noOpUpdateActivateAndDeactivateSkipAuditAndSessionInvalidation() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        AdminUser activeOp = userWithId("Op", "op@example.com", AdminRole.OPERATOR, Set.of(AdminModule.ORDERS));
        AdminUser inactiveOp = userWithId("Off", "off@example.com", AdminRole.OPERATOR, Set.of(AdminModule.ORDERS));
        inactiveOp.deactivate();
        signInAs(admin);
        when(adminUserQueries.findStateById(activeOp.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.OPERATOR, true)));
        when(adminUserQueries.lockById(activeOp.getId())).thenReturn(Optional.of(activeOp));
        when(adminUserQueries.findStateById(inactiveOp.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.OPERATOR, false)));
        when(adminUserQueries.lockById(inactiveOp.getId())).thenReturn(Optional.of(inactiveOp));
        when(adminUserMapper.toDetailResponse(any(AdminUser.class)))
                .thenAnswer(invocation -> toDetail(invocation.getArgument(0)));

        service.update(activeOp.getId(),
                new UpdateAdminUserRequest("Op", AdminRole.OPERATOR, Set.of(AdminModule.ORDERS)));
        service.activate(activeOp.getId());
        service.deactivate(inactiveOp.getId());

        verify(adminUserRepository, never()).saveAndFlush(any());
        verifyNoInteractions(adminAuditLog, sessionInvalidator);
    }

    @Test
    void renamingOnlyUpdatesWithoutInvalidatingSessions() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        AdminUser operator = userWithId("Op", "op@example.com", AdminRole.OPERATOR, Set.of(AdminModule.ORDERS));
        signInAs(admin);
        when(adminUserQueries.findStateById(operator.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.OPERATOR, true)));
        when(adminUserQueries.lockById(operator.getId())).thenReturn(Optional.of(operator));
        when(adminUserMapper.toDetailResponse(operator)).thenAnswer(invocation -> toDetail(invocation.getArgument(0)));

        AdminUserDetailResponse updated = service.update(operator.getId(),
                new UpdateAdminUserRequest("Op New", AdminRole.OPERATOR, Set.of(AdminModule.ORDERS)));

        assertThat(updated.name()).isEqualTo("Op New");
        verify(adminAuditLog).record(eq(AuditLogService.ADMIN_USER_UPDATED), eq(AuditLogService.ADMIN_USER_ENTITY),
                eq(operator.getId()), any(), any());
        verifyNoInteractions(sessionInvalidator);
    }

    @Test
    void deactivateAndActivateAuditSafeSnapshotsAndDeactivateRevokesSessions() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        AdminUser operator = userWithId("Op", "op@example.com", AdminRole.OPERATOR, Set.of(AdminModule.ORDERS));
        operator.enableTwoFactor("enc-secret", "[]", 5L);
        signInAs(admin);
        when(adminUserQueries.findStateById(operator.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.OPERATOR, true)));
        when(adminUserQueries.lockById(operator.getId())).thenReturn(Optional.of(operator));
        when(adminUserMapper.toDetailResponse(operator)).thenAnswer(invocation -> toDetail(invocation.getArgument(0)));

        AdminUserDetailResponse deactivated = service.deactivate(operator.getId());
        assertThat(deactivated.active()).isFalse();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> deactivateBefore = ArgumentCaptor.forClass(Map.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> deactivateAfter = ArgumentCaptor.forClass(Map.class);
        verify(adminAuditLog).record(eq(AuditLogService.ADMIN_USER_DEACTIVATED), eq(AuditLogService.ADMIN_USER_ENTITY),
                eq(operator.getId()), deactivateBefore.capture(), deactivateAfter.capture());
        assertSnapshotSafe(deactivateBefore.getValue(), "enc-secret");
        assertSnapshotSafe(deactivateAfter.getValue(), "enc-secret");
        assertThat(deactivateBefore.getValue()).containsEntry("active", true);
        assertThat(deactivateAfter.getValue()).containsEntry("active", false);
        verify(sessionInvalidator).invalidateSessionsFor("op@example.com");

        AdminUserDetailResponse reactivated = service.activate(operator.getId());
        assertThat(reactivated.active()).isTrue();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> activateBefore = ArgumentCaptor.forClass(Map.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> activateAfter = ArgumentCaptor.forClass(Map.class);
        verify(adminAuditLog).record(eq(AuditLogService.ADMIN_USER_ACTIVATED), eq(AuditLogService.ADMIN_USER_ENTITY),
                eq(operator.getId()), activateBefore.capture(), activateAfter.capture());
        assertSnapshotSafe(activateBefore.getValue(), "enc-secret");
        assertSnapshotSafe(activateAfter.getValue(), "enc-secret");
        assertThat(activateBefore.getValue()).containsEntry("active", false);
        assertThat(activateAfter.getValue()).containsEntry("active", true);
    }

    @Test
    void blocksSelfDeactivationSelfAccessChangeAndSelfTwoFactorReset() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        admin.enableTwoFactor("enc-secret", "[]", 1L);
        signInAs(admin);
        when(adminUserQueries.findStateById(admin.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.ADMIN, true)));
        when(adminUserQueries.lockById(admin.getId())).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> service.deactivate(admin.getId()))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("cannot-deactivate-self");
        assertThatThrownBy(() -> service.update(admin.getId(),
                new UpdateAdminUserRequest("Admin", AdminRole.MANAGER, Set.of(AdminModule.AUDIT))))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("cannot-change-own-access");
        assertThatThrownBy(() -> service.resetTwoFactor(admin.getId()))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("cannot-reset-own-2fa");
        verifyNoInteractions(adminAuditLog, sessionInvalidator);
    }

    @Test
    void blocksDeactivatingOrDemotingTheLastActiveAdmin() {
        AdminUser actor = userWithId("Actor", "actor@example.com", AdminRole.ADMIN, Set.of());
        AdminUser target = userWithId("Target", "target@example.com", AdminRole.ADMIN, Set.of());
        signInAs(actor);
        when(adminUserQueries.findStateById(target.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.ADMIN, true)));
        when(adminUserQueries.lockActiveAdmins()).thenReturn(List.of(target));

        assertThatThrownBy(() -> service.deactivate(target.getId()))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("last-active-admin");
        assertThatThrownBy(() -> service.update(target.getId(),
                new UpdateAdminUserRequest("Target", AdminRole.MANAGER, Set.of(AdminModule.ORDERS))))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("last-active-admin");
        verifyNoInteractions(adminAuditLog, sessionInvalidator);
    }

    @Test
    void handlesTargetMissingFromLockedActiveAdminsAndConcurrentPromotion() {
        AdminUser actor = userWithId("Actor", "actor@example.com", AdminRole.ADMIN, Set.of());
        AdminUser demotedConcurrently = userWithId("Target", "target@example.com", AdminRole.MANAGER, Set.of());
        AdminUser deactivatedConcurrently = userWithId("Off", "off@example.com", AdminRole.ADMIN, Set.of());
        deactivatedConcurrently.deactivate();
        AdminUser promotedConcurrently = userWithId("Promoted", "promoted@example.com", AdminRole.ADMIN, Set.of());
        signInAs(actor);
        when(adminUserMapper.toDetailResponse(any(AdminUser.class)))
                .thenAnswer(invocation -> toDetail(invocation.getArgument(0)));

        when(adminUserQueries.findStateById(demotedConcurrently.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.ADMIN, true)));
        when(adminUserQueries.lockActiveAdmins()).thenReturn(List.of(actor));
        when(adminUserQueries.lockById(demotedConcurrently.getId())).thenReturn(Optional.of(demotedConcurrently));

        assertThatThrownBy(() -> service.update(demotedConcurrently.getId(),
                new UpdateAdminUserRequest("Target", AdminRole.OPERATOR, Set.of())))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("concurrent-modification");
        assertThatThrownBy(() -> service.deactivate(demotedConcurrently.getId()))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("concurrent-modification");

        when(adminUserQueries.findStateById(deactivatedConcurrently.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.ADMIN, true)));
        when(adminUserQueries.lockById(deactivatedConcurrently.getId()))
                .thenReturn(Optional.of(deactivatedConcurrently));
        AdminUserDetailResponse noOp = service.deactivate(deactivatedConcurrently.getId());
        assertThat(noOp.active()).isFalse();

        when(adminUserQueries.findStateById(promotedConcurrently.getId()))
                .thenReturn(Optional.of(new TargetState(AdminRole.OPERATOR, true)));
        when(adminUserQueries.lockById(promotedConcurrently.getId())).thenReturn(Optional.of(promotedConcurrently));
        assertThatThrownBy(() -> service.deactivate(promotedConcurrently.getId()))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("concurrent-modification");
        verifyNoInteractions(adminAuditLog, sessionInvalidator);
    }

    @Test
    void resetTwoFactorClearsFieldsAuditsWithoutSecretsAndInvalidatesSessionsIncludingInactiveUser() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        AdminUser target = userWithId("Op", "op@example.com", AdminRole.OPERATOR, Set.of(AdminModule.ORDERS));
        target.enableTwoFactor("enc-secret", "[{\"hash\":\"$argon2id$x\"}]", 42L);
        target.deactivate();
        signInAs(admin);
        when(adminUserQueries.lockById(target.getId())).thenReturn(Optional.of(target));
        when(adminUserMapper.toDetailResponse(target)).thenAnswer(invocation -> toDetail(invocation.getArgument(0)));

        AdminUserDetailResponse result = service.resetTwoFactor(target.getId());

        assertThat(result.twoFactorEnabled()).isFalse();
        assertThat(target.getTotpSecretEnc()).isNull();
        assertThat(target.getRecoveryCodesJson()).isNull();
        assertThat(target.getTotpLastUsedStep()).isNull();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> beforeCaptor = ArgumentCaptor.forClass(Map.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> afterCaptor = ArgumentCaptor.forClass(Map.class);
        verify(adminAuditLog).record(eq(AuditLogService.ADMIN_USER_2FA_RESET), eq(AuditLogService.ADMIN_USER_ENTITY),
                eq(target.getId()), beforeCaptor.capture(), afterCaptor.capture());
        assertSnapshotSafe(beforeCaptor.getValue(), "enc-secret");
        assertSnapshotSafe(afterCaptor.getValue(), "enc-secret");
        assertThat(beforeCaptor.getValue()).containsEntry("twoFactorEnabled", true);
        assertThat(afterCaptor.getValue()).containsEntry("twoFactorEnabled", false);
        verify(sessionInvalidator).invalidateSessionsFor("op@example.com");
    }

    @Test
    void resetTwoFactorRejectsWhenNotEnabled() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        AdminUser target = userWithId("Op", "op@example.com", AdminRole.OPERATOR, Set.of());
        signInAs(admin);
        when(adminUserQueries.lockById(target.getId())).thenReturn(Optional.of(target));

        assertThatThrownBy(() -> service.resetTwoFactor(target.getId()))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("two-factor-not-enabled");
    }

    @Test
    void missingUserThrowsNotFound() {
        AdminUser admin = userWithId("Admin", "admin@example.com", AdminRole.ADMIN, Set.of());
        signInAs(admin);
        UUID id = UUID.randomUUID();
        when(adminUserRepository.findWithModulesById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id)).isInstanceOf(NotFoundException.class);
    }

    private void signInAs(AdminUser actor) {
        when(adminUserRepository.findByEmail(actor.getEmail())).thenReturn(Optional.of(actor));
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(actor.getEmail(), null, List.of()));
    }

    private static void assertSnapshotSafe(Map<String, Object> snapshot, String forbiddenSecret) {
        assertThat(snapshot).doesNotContainKeys("password", "passwordHash", "totpSecretEnc", "recoveryCodes");
        String rendered = snapshot.toString();
        assertThat(rendered).doesNotContain("$argon2id$");
        if (forbiddenSecret != null) {
            assertThat(rendered).doesNotContain(forbiddenSecret);
        }
    }

    private static AdminUser userWithId(String name, String email, AdminRole role, Set<AdminModule> modules) {
        AdminUser user = new AdminUser(name, email, "$argon2id$hash", role, modules);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }

    private static AdminUserDetailResponse toDetail(AdminUser user) {
        return new AdminUserDetailResponse(user.getId(), user.getName(), user.getEmail(), user.getRole(),
                user.effectiveModulesSorted(), user.isActive(), user.isTwoFactorEnabled(), user.getCreatedAt());
    }
}
