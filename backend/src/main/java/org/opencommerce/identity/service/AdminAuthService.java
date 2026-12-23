package org.opencommerce.identity.service;

import java.util.Optional;
import org.opencommerce.identity.dto.AdminLoginRequest;
import org.opencommerce.identity.dto.AdminUserResponse;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.mapper.AdminUserMapper;
import org.opencommerce.identity.repository.AdminUserRepository;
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

    public AdminAuthService(AuthenticationManager authenticationManager, AdminUserRepository adminUserRepository,
            AdminUserMapper adminUserMapper) {
        this.authenticationManager = authenticationManager;
        this.adminUserRepository = adminUserRepository;
        this.adminUserMapper = adminUserMapper;
    }

    public Authentication authenticate(AdminLoginRequest request) {
        try {
            return authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                    AdminUser.normalizeEmail(request.email()), request.password()));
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
