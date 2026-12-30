package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.opencommerce.identity.LockoutScope;
import org.opencommerce.identity.dto.AdminLoginRequest;
import org.opencommerce.shared.error.TooManyAttemptsException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.Authentication;

class AdminAuthServiceTest {

    private static final String EMAIL = "owner@example.com";
    private static final String CLIENT_IP = "203.0.113.7";

    private final AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
    private final LoginAttemptTracker loginAttemptTracker = mock(LoginAttemptTracker.class);
    private final AdminAuthService adminAuthService =
            new AdminAuthService(authenticationManager, null, null, null, loginAttemptTracker, null, null);
    private final AdminLoginRequest request = new AdminLoginRequest("Owner@Example.com", "password");

    @Test
    void successCountsIpThenEmailAndThenForgivesBoth() {
        Authentication authentication = mock(Authentication.class);
        when(authenticationManager.authenticate(argThat(token -> EMAIL.equals(token.getName()))))
                .thenReturn(authentication);

        assertThat(adminAuthService.authenticate(request, CLIENT_IP)).isSameAs(authentication);

        InOrder order = inOrder(loginAttemptTracker, authenticationManager);
        order.verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);
        order.verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_EMAIL, EMAIL);
        order.verify(authenticationManager).authenticate(any());
        order.verify(loginAttemptTracker).clear(LockoutScope.ADMIN_EMAIL, EMAIL);
        order.verify(loginAttemptTracker).undoAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);
    }

    @Test
    void badCredentialsKeepBothAttemptsCounted() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> adminAuthService.authenticate(request, CLIENT_IP))
                .isInstanceOf(BadCredentialsException.class);

        verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);
        verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_EMAIL, EMAIL);
        verifyNoMoreInteractions(loginAttemptTracker);
    }

    @Test
    void lockedEmailNeverReachesThePasswordCheckAndGivesBackTheIpAttempt() {
        doThrow(new TooManyAttemptsException(Duration.ofMinutes(1)))
                .when(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_EMAIL, EMAIL);

        assertThatThrownBy(() -> adminAuthService.authenticate(request, CLIENT_IP))
                .isInstanceOf(TooManyAttemptsException.class);

        verifyNoInteractions(authenticationManager);
        verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);
        verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_EMAIL, EMAIL);
        verify(loginAttemptTracker).undoAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);
        verifyNoMoreInteractions(loginAttemptTracker);
    }

    @Test
    void lockedIpDoesNotCountAgainstTheEmail() {
        doThrow(new TooManyAttemptsException(Duration.ofMinutes(1)))
                .when(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);

        assertThatThrownBy(() -> adminAuthService.authenticate(request, CLIENT_IP))
                .isInstanceOf(TooManyAttemptsException.class);

        verifyNoInteractions(authenticationManager);
        verify(loginAttemptTracker).registerAttempt(LockoutScope.ADMIN_IP, CLIENT_IP);
        verifyNoMoreInteractions(loginAttemptTracker);
    }

    @Test
    void disabledAccountIsReportedAsBadCredentials() {
        when(authenticationManager.authenticate(any())).thenThrow(new DisabledException("User is disabled"));

        assertThatThrownBy(() -> adminAuthService.authenticate(request, CLIENT_IP))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void infrastructureFailureIsNotReportedAsBadCredentials() {
        RuntimeException databaseFailure = new RuntimeException("database down");
        when(authenticationManager.authenticate(any()))
                .thenThrow(new InternalAuthenticationServiceException("failure", databaseFailure));

        assertThatThrownBy(() -> adminAuthService.authenticate(request, CLIENT_IP))
                .isInstanceOf(IllegalStateException.class)
                .hasRootCause(databaseFailure);
    }
}
