package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.opencommerce.identity.dto.AdminLoginRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;

class AdminAuthServiceTest {

    private final AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
    private final AdminAuthService adminAuthService = new AdminAuthService(authenticationManager, null, null, null);
    private final AdminLoginRequest request = new AdminLoginRequest("owner@example.com", "password");

    @Test
    void disabledAccountIsReportedAsBadCredentials() {
        when(authenticationManager.authenticate(any())).thenThrow(new DisabledException("User is disabled"));

        assertThatThrownBy(() -> adminAuthService.login(request, new MockHttpServletRequest(),
                new MockHttpServletResponse()))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void infrastructureFailureIsNotReportedAsBadCredentials() {
        RuntimeException databaseFailure = new RuntimeException("database down");
        when(authenticationManager.authenticate(any()))
                .thenThrow(new InternalAuthenticationServiceException("failure", databaseFailure));

        assertThatThrownBy(() -> adminAuthService.login(request, new MockHttpServletRequest(),
                new MockHttpServletResponse()))
                .isInstanceOf(IllegalStateException.class)
                .hasRootCause(databaseFailure);
    }
}
