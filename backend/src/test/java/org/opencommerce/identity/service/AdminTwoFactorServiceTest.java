package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.LockoutScope;
import org.opencommerce.identity.mapper.AdminUserMapper;
import org.opencommerce.identity.repository.AdminUserQueries;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.shared.config.StoreProperties;
import org.opencommerce.shared.crypto.SecretCipher;
import org.opencommerce.shared.error.TooManyAttemptsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

class AdminTwoFactorServiceTest {

    private static final String EMAIL = "admin@example.com";
    private static final String CLIENT_IP = "203.0.113.9";

    private final AdminUserRepository adminUserRepository = mock(AdminUserRepository.class);
    private final LoginAttemptTracker loginAttemptTracker = mock(LoginAttemptTracker.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);

    private final AdminTwoFactorService service = new AdminTwoFactorService(
            adminUserRepository, mock(AdminUserQueries.class), mock(AdminUserDetailsService.class),
            mock(AdminUserMapper.class), mock(SecretCipher.class), new StoreProperties("open-commerce", "BRL"),
            loginAttemptTracker, auditLogService, mock(PasswordEncoder.class),
            JsonMapper.builder().build(), Clock.systemUTC(), mock(PlatformTransactionManager.class));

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
