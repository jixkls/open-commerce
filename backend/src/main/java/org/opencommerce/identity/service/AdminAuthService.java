package org.opencommerce.identity.service;

import java.util.Optional;
import org.opencommerce.identity.LockoutScope;
import org.opencommerce.identity.dto.AdminLoginRequest;
import org.opencommerce.identity.dto.AdminUserResponse;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.helper.ClientIpKey;
import org.opencommerce.identity.mapper.AdminUserMapper;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.shared.error.TooManyAttemptsException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;

@ConditionalOnWebApplication(type = Type.SERVLET)
@Service
public class AdminAuthService {

    private final AuthenticationManager authenticationManager;
    private final AdminUserRepository adminUserRepository;
    private final AdminUserMapper adminUserMapper;
    private final LoginAttemptTracker loginAttemptTracker;
    private final AuditLogService auditLogService;

    public AdminAuthService(AuthenticationManager authenticationManager, AdminUserRepository adminUserRepository,
            AdminUserMapper adminUserMapper, LoginAttemptTracker loginAttemptTracker,
            AuditLogService auditLogService) {
        this.authenticationManager = authenticationManager;
        this.adminUserRepository = adminUserRepository;
        this.adminUserMapper = adminUserMapper;
        this.loginAttemptTracker = loginAttemptTracker;
        this.auditLogService = auditLogService;
    }

    /** Authenticates and records the login in the audit log; failed attempts are not recorded. */
    public Authentication login(AdminLoginRequest request, String clientIp) {
        Authentication authentication = authenticate(request, clientIp);
        auditLogService.recordAuthentication(authentication.getName(), AuditLogService.ADMIN_LOGIN);
        return authentication;
    }

    /** Must run before the security context is cleared, while the admin is still known. */
    public void recordLogout(Authentication authentication) {
        auditLogService.recordAuthentication(authentication.getName(), AuditLogService.ADMIN_LOGOUT);
    }

    public Authentication authenticate(AdminLoginRequest request, String clientIp) {
        String email = AdminUser.normalizeEmail(request.email());
        String clientIpKey = ClientIpKey.of(clientIp);
        loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_IP, clientIpKey);
        try {
            loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_EMAIL, email);
        } catch (TooManyAttemptsException emailLocked) {
            // No password was checked: counting it would let a locked account lock everyone behind the same IP.
            loginAttemptTracker.undoAttempt(LockoutScope.ADMIN_IP, clientIpKey);
            throw emailLocked;
        }

        Authentication authentication = checkCredentials(email, request.password());

        loginAttemptTracker.clear(LockoutScope.ADMIN_EMAIL, email);
        loginAttemptTracker.undoAttempt(LockoutScope.ADMIN_IP, clientIpKey);
        return authentication;
    }

    private Authentication checkCredentials(String email, String password) {
        try {
            return authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(email, password));
        } catch (InternalAuthenticationServiceException infrastructureFailure) {
            // Not a credential problem (e.g. database down while loading the user): must surface as a 500.
            throw new IllegalStateException("Admin authentication failed unexpectedly", infrastructureFailure);
        } catch (AuthenticationException authenticationFailure) {
            // Same response for unknown email, wrong password and inactive user, to avoid account enumeration.
            throw new BadCredentialsException("Invalid email or password");
        }
    }

    public AdminUserResponse toResponse(Authentication authentication) {
        return adminUserMapper.toResponse(adminUserRepository.findByEmail(authentication.getName()).orElseThrow());
    }

    public Optional<AdminUserResponse> currentUser(Authentication authentication) {
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }
        return adminUserRepository.findByEmail(authentication.getName()).map(adminUserMapper::toResponse);
    }
}
