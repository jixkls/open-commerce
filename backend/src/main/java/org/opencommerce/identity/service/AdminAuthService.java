package org.opencommerce.identity.service;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.opencommerce.identity.AdminAuthStatus;
import org.opencommerce.identity.LockoutScope;
import org.opencommerce.identity.TwoFactorAuthority;
import org.opencommerce.identity.dto.AdminLoginRequest;
import org.opencommerce.identity.dto.AdminSessionResponse;
import org.opencommerce.identity.dto.AdminUserResponse;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.helper.ClientIpKey;
import org.opencommerce.identity.mapper.AdminUserMapper;
import org.opencommerce.identity.repository.AdminUserQueries;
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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@ConditionalOnWebApplication(type = Type.SERVLET)
@Service
public class AdminAuthService {

    private final AuthenticationManager authenticationManager;
    private final AdminUserRepository adminUserRepository;
    private final AdminUserQueries adminUserQueries;
    private final AdminUserMapper adminUserMapper;
    private final LoginAttemptTracker loginAttemptTracker;
    private final AuditLogService auditLogService;
    private final TransactionTemplate transactionTemplate;

    public AdminAuthService(AuthenticationManager authenticationManager, AdminUserRepository adminUserRepository,
            AdminUserQueries adminUserQueries, AdminUserMapper adminUserMapper,
            LoginAttemptTracker loginAttemptTracker, AuditLogService auditLogService,
            PlatformTransactionManager transactionManager) {
        this.authenticationManager = authenticationManager;
        this.adminUserRepository = adminUserRepository;
        this.adminUserQueries = adminUserQueries;
        this.adminUserMapper = adminUserMapper;
        this.loginAttemptTracker = loginAttemptTracker;
        this.auditLogService = auditLogService;
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
    }

    public record PendingAuthResult(Authentication authentication, AdminSessionResponse response) {
    }

    public PendingAuthResult startPendingAuthentication(AdminLoginRequest request, String clientIp) {
        return startPendingAuthentication(request, clientIp, result -> {
        });
    }

    public PendingAuthResult startPendingAuthentication(AdminLoginRequest request, String clientIp,
            Consumer<PendingAuthResult> onSessionReady) {
        Authentication passwordAuth = authenticate(request, clientIp);
        return transactionTemplate.execute(status -> {
            AdminUser adminUser = adminUserQueries.lockByEmail(passwordAuth.getName())
                    .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));
            if (!adminUser.isActive()) {
                throw new BadCredentialsException("Invalid email or password");
            }
            boolean enrolled = adminUser.isTwoFactorEnabled();
            String authority = enrolled ? TwoFactorAuthority.VERIFICATION : TwoFactorAuthority.ENROLLMENT;
            AdminAuthStatus authStatus = enrolled
                    ? AdminAuthStatus.TWO_FACTOR_VERIFICATION_REQUIRED
                    : AdminAuthStatus.TWO_FACTOR_ENROLLMENT_REQUIRED;
            Authentication pendingAuth = UsernamePasswordAuthenticationToken.authenticated(
                    adminUser.getEmail(), null, List.of(new SimpleGrantedAuthority(authority)));
            PendingAuthResult result = new PendingAuthResult(pendingAuth,
                    new AdminSessionResponse(authStatus, null, adminUser.getEmail()));
            onSessionReady.accept(result);
            return result;
        });
    }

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

    public AdminSessionResponse sessionResponse(Authentication authentication) {
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            return new AdminSessionResponse(AdminAuthStatus.ANONYMOUS, null, null);
        }
        if (hasAuthority(authentication, TwoFactorAuthority.ENROLLMENT)) {
            return new AdminSessionResponse(AdminAuthStatus.TWO_FACTOR_ENROLLMENT_REQUIRED, null,
                    authentication.getName());
        }
        if (hasAuthority(authentication, TwoFactorAuthority.VERIFICATION)) {
            return new AdminSessionResponse(AdminAuthStatus.TWO_FACTOR_VERIFICATION_REQUIRED, null,
                    authentication.getName());
        }
        return currentUser(authentication)
                .map(user -> new AdminSessionResponse(AdminAuthStatus.AUTHENTICATED, user, null))
                .orElseGet(() -> new AdminSessionResponse(AdminAuthStatus.ANONYMOUS, null, null));
    }

    public boolean isFullyAuthenticated(Authentication authentication) {
        return authentication != null
                && !(authentication instanceof AnonymousAuthenticationToken)
                && authentication.isAuthenticated()
                && !hasAuthority(authentication, TwoFactorAuthority.ENROLLMENT)
                && !hasAuthority(authentication, TwoFactorAuthority.VERIFICATION);
    }

    public Optional<AdminUserResponse> currentUser(Authentication authentication) {
        if (!isFullyAuthenticated(authentication)) {
            return Optional.empty();
        }
        return adminUserRepository.findByEmail(authentication.getName())
                .filter(AdminUser::isActive)
                .map(adminUserMapper::toResponse);
    }

    private static boolean hasAuthority(Authentication authentication, String authority) {
        return authentication.getAuthorities().stream()
                .anyMatch(granted -> authority.equals(granted.getAuthority()));
    }
}
