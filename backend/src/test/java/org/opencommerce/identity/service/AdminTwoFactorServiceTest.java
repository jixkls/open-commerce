package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.LockoutScope;
import org.opencommerce.identity.dto.AdminUserResponse;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.helper.RecoveryCodeHelper;
import org.opencommerce.identity.helper.TotpHelper;
import org.opencommerce.identity.mapper.AdminUserMapper;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.shared.config.StoreProperties;
import org.opencommerce.shared.crypto.AesGcmSecretCipher;
import org.opencommerce.shared.crypto.SecretCipher;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.error.TooManyAttemptsException;
import org.springframework.security.core.userdetails.User;
import tools.jackson.databind.json.JsonMapper;

class AdminTwoFactorServiceTest {

    private static final String EMAIL = "admin@example.com";
    private static final String CLIENT_IP = "203.0.113.9";
    private static final Instant NOW = Instant.ofEpochSecond(1_700_000_000L);

    private final AdminUserRepository adminUserRepository = mock(AdminUserRepository.class);
    private final AdminUserDetailsService adminUserDetailsService = mock(AdminUserDetailsService.class);
    private final AdminUserMapper adminUserMapper = mock(AdminUserMapper.class);
    private final SecretCipher secretCipher = new AesGcmSecretCipher(new byte[32]);
    private final StoreProperties storeProperties = new StoreProperties("open-commerce", "BRL");
    private final LoginAttemptTracker loginAttemptTracker = mock(LoginAttemptTracker.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private final AdminTwoFactorService service = new AdminTwoFactorService(
            adminUserRepository, adminUserDetailsService, adminUserMapper, secretCipher,
            storeProperties, loginAttemptTracker, auditLogService, jsonMapper, clock);

    @Test
    void enrollPersistsEncryptedSecretRecoveryCodesAndAudits() {
        AdminUser admin = new AdminUser("Admin", EMAIL, "hash", AdminRole.ADMIN);
        when(adminUserRepository.findByEmail(EMAIL)).thenReturn(Optional.of(admin));
        when(adminUserDetailsService.loadUserByUsername(EMAIL)).thenReturn(
                User.withUsername(EMAIL).password("hash").roles("ADMIN").build());
        when(adminUserMapper.toResponse(admin)).thenReturn(
                new AdminUserResponse(null, "Admin", EMAIL, AdminRole.ADMIN, List.of()));

        var setup = service.startSetup(EMAIL);
        String validCode = TotpHelper.generateCode(setup.response().secret(), TotpHelper.timeStep(NOW));

        var result = service.enroll(EMAIL, setup.encryptedSecret(), validCode);

        assertThat(result.response().recoveryCodes()).hasSize(8);
        assertThat(admin.isTwoFactorEnabled()).isTrue();
        assertThat(admin.getTotpSecretEnc()).isEqualTo(setup.encryptedSecret());
        assertThat(secretCipher.decrypt(admin.getTotpSecretEnc())).isEqualTo(setup.response().secret());
        assertThat(admin.getRecoveryCodesJson()).doesNotContain(result.response().recoveryCodes().getFirst());
        verify(auditLogService).recordAuthenticationEvent(any(), any(), any());
        verify(auditLogService).recordAuthentication(EMAIL, AuditLogService.ADMIN_LOGIN);
    }

    @Test
    void verifyWithValidTotpClearsLockoutAndUpdatesLastUsedStep() {
        String secret = TotpHelper.generateSecret();
        long step = TotpHelper.timeStep(NOW);
        AdminUser admin = new AdminUser("Admin", EMAIL, "hash", AdminRole.ADMIN);
        admin.enableTwoFactor(secretCipher.encrypt(secret), "[]", step - 1);
        when(adminUserRepository.findByEmail(EMAIL)).thenReturn(Optional.of(admin));
        when(adminUserDetailsService.loadUserByUsername(EMAIL)).thenReturn(
                User.withUsername(EMAIL).password("hash").roles("ADMIN").build());
        when(adminUserMapper.toResponse(admin)).thenReturn(
                new AdminUserResponse(null, "Admin", EMAIL, AdminRole.ADMIN, List.of()));

        service.verify(EMAIL, TotpHelper.generateCode(secret, step), CLIENT_IP);

        assertThat(admin.getTotpLastUsedStep()).isEqualTo(step);
        InOrder order = inOrder(loginAttemptTracker);
        order.verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);
        order.verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_2FA, EMAIL);
        order.verify(loginAttemptTracker).clear(LockoutScope.ADMIN_2FA, EMAIL);
        order.verify(loginAttemptTracker).undoAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);
        verify(auditLogService).recordAuthentication(EMAIL, AuditLogService.ADMIN_LOGIN);
    }

    @Test
    void verifyWithRecoveryCodeMarksUsedAndAudits() {
        String secret = TotpHelper.generateSecret();
        var batch = RecoveryCodeHelper.generateBatch();
        AdminUser admin = new AdminUser("Admin", EMAIL, "hash", AdminRole.ADMIN);
        admin.enableTwoFactor(secretCipher.encrypt(secret), jsonMapper.writeValueAsString(batch.storedCodes()), 1L);
        when(adminUserRepository.findByEmail(EMAIL)).thenReturn(Optional.of(admin));
        when(adminUserDetailsService.loadUserByUsername(EMAIL)).thenReturn(
                User.withUsername(EMAIL).password("hash").roles("ADMIN").build());
        when(adminUserMapper.toResponse(admin)).thenReturn(
                new AdminUserResponse(null, "Admin", EMAIL, AdminRole.ADMIN, List.of()));

        service.verify(EMAIL, batch.plaintextCodes().getFirst(), CLIENT_IP);

        assertThat(admin.getRecoveryCodesJson()).contains(NOW.toString());
        verify(auditLogService).recordAuthenticationEvent(
                EMAIL, AuditLogService.ADMIN_2FA_RECOVERY_CODE_USED, java.util.Map.of("remainingRecoveryCodes", 7));
        verify(auditLogService).recordAuthentication(EMAIL, AuditLogService.ADMIN_LOGIN);
    }

    @Test
    void verifyRejectsWrongCodeWithoutClearingLockout() {
        String secret = TotpHelper.generateSecret();
        AdminUser admin = new AdminUser("Admin", EMAIL, "hash", AdminRole.ADMIN);
        admin.enableTwoFactor(secretCipher.encrypt(secret), "[]", 1L);
        when(adminUserRepository.findByEmail(EMAIL)).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> service.verify(EMAIL, "000000", CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("invalid-two-factor-code");

        verify(loginAttemptTracker, never()).clear(any(), any());
        verify(loginAttemptTracker, never()).undoAttempt(any(), any());
        verifyNoInteractions(auditLogService);
    }

    @Test
    void verifyUndoesIpAttemptWhenTwoFactorScopeIsLocked() {
        doThrow(new TooManyAttemptsException(Duration.ofMinutes(1)))
                .when(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_2FA, EMAIL);

        assertThatThrownBy(() -> service.verify(EMAIL, "123456", CLIENT_IP))
                .isInstanceOf(TooManyAttemptsException.class);

        verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);
        verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_2FA, EMAIL);
        verify(loginAttemptTracker).undoAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);
        verifyNoInteractions(adminUserRepository, auditLogService);
    }
}
