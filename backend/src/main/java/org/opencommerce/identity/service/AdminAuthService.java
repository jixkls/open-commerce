package org.opencommerce.identity.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;

@ConditionalOnWebApplication(type = Type.SERVLET)
@Service
public class AdminAuthService {

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final AdminUserRepository adminUserRepository;
    private final AdminUserMapper adminUserMapper;
    private final SecurityContextLogoutHandler securityContextLogoutHandler = new SecurityContextLogoutHandler();

    public AdminAuthService(AuthenticationManager authenticationManager,
            SecurityContextRepository securityContextRepository, AdminUserRepository adminUserRepository,
            AdminUserMapper adminUserMapper) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.adminUserRepository = adminUserRepository;
        this.adminUserMapper = adminUserMapper;
    }

    public AdminUserResponse login(AdminLoginRequest request, HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        Authentication authentication = authenticate(request);
        AdminUser adminUser = adminUserRepository.findByEmail(authentication.getName()).orElseThrow();

        if (httpRequest.getSession(false) != null) {
            httpRequest.changeSessionId();
        }
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
        securityContextRepository.saveContext(securityContext, httpRequest, httpResponse);
        return adminUserMapper.toResponse(adminUser);
    }

    public void logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        securityContextLogoutHandler.logout(httpRequest, httpResponse,
                SecurityContextHolder.getContext().getAuthentication());
    }

    public Optional<AdminUserResponse> currentUser(Authentication authentication) {
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }
        return adminUserRepository.findByEmail(authentication.getName()).map(adminUserMapper::toResponse);
    }

    private Authentication authenticate(AdminLoginRequest request) {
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
}
