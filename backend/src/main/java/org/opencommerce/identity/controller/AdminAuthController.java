package org.opencommerce.identity.controller;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.opencommerce.identity.AdminAuthStatus;
import org.opencommerce.identity.dto.AdminLoginRequest;
import org.opencommerce.identity.dto.AdminSessionResponse;
import org.opencommerce.identity.dto.AdminUserResponse;
import org.opencommerce.identity.dto.TwoFactorCodeRequest;
import org.opencommerce.identity.dto.TwoFactorEnrollResponse;
import org.opencommerce.identity.dto.TwoFactorSetupResponse;
import org.opencommerce.identity.service.AdminAuthService;
import org.opencommerce.identity.service.AdminAuthService.PendingAuthResult;
import org.opencommerce.identity.service.AdminSessionInvalidator;
import org.opencommerce.identity.service.AdminTwoFactorService;
import org.opencommerce.identity.service.AdminTwoFactorService.EnrollmentResult;
import org.opencommerce.identity.service.AdminTwoFactorService.PendingSetup;
import org.opencommerce.identity.service.AdminTwoFactorService.VerificationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InsufficientAuthenticationException;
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

    static final String PENDING_TOTP_SECRET_ATTR = "OC_PENDING_TOTP_SECRET_ENC";

    private static final Logger LOGGER = LoggerFactory.getLogger(AdminAuthController.class);

    private final AdminAuthService adminAuthService;
    private final AdminTwoFactorService adminTwoFactorService;
    private final AdminSessionInvalidator sessionInvalidator;
    private final SecurityContextRepository securityContextRepository;
    private final SecurityContextLogoutHandler securityContextLogoutHandler = new SecurityContextLogoutHandler();

    public AdminAuthController(AdminAuthService adminAuthService, AdminTwoFactorService adminTwoFactorService,
            AdminSessionInvalidator sessionInvalidator, SecurityContextRepository securityContextRepository) {
        this.adminAuthService = adminAuthService;
        this.adminTwoFactorService = adminTwoFactorService;
        this.sessionInvalidator = sessionInvalidator;
        this.securityContextRepository = securityContextRepository;
    }

    @GetMapping(path = "/session", produces = MediaType.APPLICATION_JSON_VALUE)
    AdminSessionResponse session(@Parameter(hidden = true) CsrfToken csrfToken,
            @Parameter(hidden = true) Authentication authentication) {
        // With csrf.spa() the token is deferred: reading it is what writes the XSRF-TOKEN cookie.
        csrfToken.getToken();
        return adminAuthService.sessionResponse(authentication);
    }

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    AdminSessionResponse login(@Valid @RequestBody AdminLoginRequest request,
            @Parameter(hidden = true) HttpServletRequest httpRequest,
            @Parameter(hidden = true) HttpServletResponse httpResponse) {
        PendingAuthResult result = adminAuthService.startPendingAuthentication(request, httpRequest.getRemoteAddr(),
                pending -> {
                    HttpSession existingSession = httpRequest.getSession(false);
                    if (existingSession != null) {
                        if (sessionInvalidator.sessionExists(existingSession.getId())) {
                            existingSession.removeAttribute(PENDING_TOTP_SECRET_ATTR);
                            httpRequest.changeSessionId();
                        } else {
                            existingSession.invalidate();
                        }
                    }
                    saveSecurityContext(pending.authentication(), httpRequest, httpResponse);
                    if (pending.response().status() == AdminAuthStatus.TWO_FACTOR_ENROLLMENT_REQUIRED) {
                        httpRequest.getSession(true).setAttribute(
                                PENDING_TOTP_SECRET_ATTR, adminTwoFactorService.generateEncryptedSecret());
                    }
                });
        return result.response();
    }

    @PostMapping(path = "/2fa/setup", produces = MediaType.APPLICATION_JSON_VALUE)
    TwoFactorSetupResponse setupTwoFactor(@Parameter(hidden = true) Authentication authentication,
            @Parameter(hidden = true) HttpServletRequest httpRequest) {
        HttpSession session = httpRequest.getSession(true);
        String existingPendingSecretEnc = (String) session.getAttribute(PENDING_TOTP_SECRET_ATTR);
        PendingSetup setup = adminTwoFactorService.startSetup(authentication.getName(), existingPendingSecretEnc);
        if (existingPendingSecretEnc == null || existingPendingSecretEnc.isBlank()) {
            session.setAttribute(PENDING_TOTP_SECRET_ATTR, setup.encryptedSecret());
        }
        return setup.response();
    }

    @PostMapping(path = "/2fa/enroll", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    TwoFactorEnrollResponse enrollTwoFactor(@Valid @RequestBody TwoFactorCodeRequest request,
            @Parameter(hidden = true) Authentication authentication,
            @Parameter(hidden = true) HttpServletRequest httpRequest,
            @Parameter(hidden = true) HttpServletResponse httpResponse) {
        HttpSession session = httpRequest.getSession(false);
        String pendingSecretEnc = session == null
                ? null
                : (String) session.getAttribute(PENDING_TOTP_SECRET_ATTR);
        EnrollmentResult result = adminTwoFactorService.enroll(
                authentication.getName(), pendingSecretEnc, request.code(),
                fullAuth -> promotePendingSession(httpRequest, httpResponse, fullAuth, true));
        return result.response();
    }

    @PostMapping(path = "/2fa/verify", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    AdminUserResponse verifyTwoFactor(@Valid @RequestBody TwoFactorCodeRequest request,
            @Parameter(hidden = true) Authentication authentication,
            @Parameter(hidden = true) HttpServletRequest httpRequest,
            @Parameter(hidden = true) HttpServletResponse httpResponse) {
        VerificationResult result = adminTwoFactorService.verify(
                authentication.getName(), request.code(), httpRequest.getRemoteAddr(),
                fullAuth -> promotePendingSession(httpRequest, httpResponse, fullAuth, false));
        return result.response();
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@Parameter(hidden = true) HttpServletRequest httpRequest,
            @Parameter(hidden = true) HttpServletResponse httpResponse) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        try {
            if (adminAuthService.isFullyAuthenticated(authentication)) {
                adminAuthService.recordLogout(authentication);
            }
        } catch (RuntimeException auditFailure) {
            LOGGER.warn("Could not record the logout of {} in the audit log", authentication.getName(), auditFailure);
        } finally {
            securityContextLogoutHandler.logout(httpRequest, httpResponse, authentication);
        }
    }

    private void promotePendingSession(HttpServletRequest httpRequest, HttpServletResponse httpResponse,
            Authentication fullAuth, boolean removePendingSecret) {
        HttpSession session = httpRequest.getSession(false);
        if (session != null) {
            if (!sessionInvalidator.sessionExists(session.getId())) {
                throw new InsufficientAuthenticationException("Session was invalidated");
            }
            if (removePendingSecret) {
                session.removeAttribute(PENDING_TOTP_SECRET_ATTR);
            }
            httpRequest.changeSessionId();
        }
        saveSecurityContext(fullAuth, httpRequest, httpResponse);
    }

    private void saveSecurityContext(Authentication authentication, HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
        securityContextRepository.saveContext(securityContext, httpRequest, httpResponse);
    }
}
