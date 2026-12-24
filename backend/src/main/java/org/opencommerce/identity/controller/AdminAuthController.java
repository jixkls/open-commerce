package org.opencommerce.identity.controller;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.opencommerce.identity.dto.AdminLoginRequest;
import org.opencommerce.identity.dto.AdminSessionResponse;
import org.opencommerce.identity.dto.AdminUserResponse;
import org.opencommerce.identity.service.AdminAuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@ConditionalOnWebApplication(type = Type.SERVLET)
@RestController
@RequestMapping("/api/admin/auth")
public class AdminAuthController {

    private static final Logger LOGGER = LoggerFactory.getLogger(AdminAuthController.class);

    private final AdminAuthService adminAuthService;
    private final SecurityContextRepository securityContextRepository;
    private final SecurityContextLogoutHandler securityContextLogoutHandler = new SecurityContextLogoutHandler();

    public AdminAuthController(AdminAuthService adminAuthService,
            SecurityContextRepository securityContextRepository) {
        this.adminAuthService = adminAuthService;
        this.securityContextRepository = securityContextRepository;
    }

    @GetMapping(path = "/session", produces = MediaType.APPLICATION_JSON_VALUE)
    AdminSessionResponse session(@Parameter(hidden = true) CsrfToken csrfToken,
            @Parameter(hidden = true) Authentication authentication) {
        // With csrf.spa() the token is deferred: reading it is what writes the XSRF-TOKEN cookie.
        csrfToken.getToken();
        return new AdminSessionResponse(adminAuthService.currentUser(authentication).orElse(null));
    }

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    AdminUserResponse login(@Valid @RequestBody AdminLoginRequest request,
            @Parameter(hidden = true) HttpServletRequest httpRequest,
            @Parameter(hidden = true) HttpServletResponse httpResponse) {
        Authentication authentication = adminAuthService.login(request, httpRequest.getRemoteAddr());
        AdminUserResponse adminUserResponse = adminAuthService.toResponse(authentication);

        if (httpRequest.getSession(false) != null) {
            httpRequest.changeSessionId();
        }
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
        securityContextRepository.saveContext(securityContext, httpRequest, httpResponse);
        return adminUserResponse;
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@Parameter(hidden = true) HttpServletRequest httpRequest,
            @Parameter(hidden = true) HttpServletResponse httpResponse) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        try {
            adminAuthService.recordLogout(authentication);
        } catch (RuntimeException auditFailure) {
            LOGGER.warn("Could not record the logout of {} in the audit log", authentication.getName(), auditFailure);
        } finally {
            securityContextLogoutHandler.logout(httpRequest, httpResponse, authentication);
        }
    }
}
