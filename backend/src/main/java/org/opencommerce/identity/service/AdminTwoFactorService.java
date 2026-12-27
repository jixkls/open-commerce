package org.opencommerce.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import org.opencommerce.identity.LockoutScope;
import org.opencommerce.identity.dto.AdminUserResponse;
import org.opencommerce.identity.dto.TwoFactorEnrollResponse;
import org.opencommerce.identity.dto.TwoFactorSetupResponse;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.helper.ClientIpKey;
import org.opencommerce.identity.helper.RecoveryCodeHelper;
import org.opencommerce.identity.helper.RecoveryCodeHelper.ConsumeResult;
import org.opencommerce.identity.helper.RecoveryCodeHelper.GeneratedCodes;
import org.opencommerce.identity.helper.RecoveryCodeHelper.StoredRecoveryCode;
import org.opencommerce.identity.helper.TotpHelper;
import org.opencommerce.identity.mapper.AdminUserMapper;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.shared.config.StoreProperties;
import org.opencommerce.shared.crypto.SecretCipher;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.error.TooManyAttemptsException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@ConditionalOnWebApplication(type = Type.SERVLET)
@Service
public class AdminTwoFactorService {

    private static final TypeReference<List<StoredRecoveryCode>> STORED_CODES_TYPE = new TypeReference<>() {
    };

    private final AdminUserRepository adminUserRepository;
    private final AdminUserDetailsService adminUserDetailsService;
    private final AdminUserMapper adminUserMapper;
    private final SecretCipher secretCipher;
    private final StoreProperties storeProperties;
    private final LoginAttemptTracker loginAttemptTracker;
    private final AuditLogService auditLogService;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public AdminTwoFactorService(AdminUserRepository adminUserRepository,
            AdminUserDetailsService adminUserDetailsService, AdminUserMapper adminUserMapper,
            SecretCipher secretCipher, StoreProperties storeProperties, LoginAttemptTracker loginAttemptTracker,
            AuditLogService auditLogService, JsonMapper jsonMapper, Clock clock) {
        this.adminUserRepository = adminUserRepository;
        this.adminUserDetailsService = adminUserDetailsService;
        this.adminUserMapper = adminUserMapper;
        this.secretCipher = secretCipher;
        this.storeProperties = storeProperties;
        this.loginAttemptTracker = loginAttemptTracker;
        this.auditLogService = auditLogService;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    public record PendingSetup(String encryptedSecret, TwoFactorSetupResponse response) {
    }

    public record EnrollmentResult(Authentication authentication, TwoFactorEnrollResponse response) {
    }

    public record VerificationResult(Authentication authentication, AdminUserResponse response) {
    }

    public PendingSetup startSetup(String email) {
        AdminUser adminUser = findActiveAdmin(email);
        if (adminUser.isTwoFactorEnabled()) {
            throw new BusinessException("two-factor-already-enabled",
                    "Two-factor authentication is already enabled");
        }
        String secret = TotpHelper.generateSecret();
        String encryptedSecret = secretCipher.encrypt(secret);
        String issuer = storeProperties.name();
        String otpauthUri = TotpHelper.buildOtpAuthUri(issuer, adminUser.getEmail(), secret);
        return new PendingSetup(encryptedSecret,
                new TwoFactorSetupResponse(secret, otpauthUri, issuer, adminUser.getEmail()));
    }

    @Transactional
    public EnrollmentResult enroll(String email, String pendingSecretEnc, String submittedCode) {
        if (pendingSecretEnc == null || pendingSecretEnc.isBlank()) {
            throw new BusinessException("two-factor-setup-required",
                    "Two-factor setup must be started before enrolling");
        }
        AdminUser adminUser = findActiveAdmin(email);
        if (adminUser.isTwoFactorEnabled()) {
            throw new BusinessException("two-factor-already-enabled",
                    "Two-factor authentication is already enabled");
        }
        String secret = secretCipher.decrypt(pendingSecretEnc);
        OptionalLong matchedStep = TotpHelper.verifyCode(secret, submittedCode, clock.instant(), null);
        if (matchedStep.isEmpty()) {
            throw new BusinessException("invalid-two-factor-code", "Invalid verification code");
        }

        GeneratedCodes generated = RecoveryCodeHelper.generateBatch();
        String recoveryCodesJson = jsonMapper.writeValueAsString(generated.storedCodes());
        adminUser.enableTwoFactor(pendingSecretEnc, recoveryCodesJson, matchedStep.getAsLong());
        adminUserRepository.saveAndFlush(adminUser);

        auditLogService.recordAuthenticationEvent(adminUser.getEmail(), AuditLogService.ADMIN_2FA_ENROLLED,
                Map.of("recoveryCodesIssued", generated.plaintextCodes().size()));
        auditLogService.recordAuthentication(adminUser.getEmail(), AuditLogService.ADMIN_LOGIN);

        Authentication fullAuth = buildFullAuthentication(adminUser.getEmail());
        return new EnrollmentResult(fullAuth,
                new TwoFactorEnrollResponse(adminUserMapper.toResponse(adminUser), generated.plaintextCodes()));
    }

    @Transactional
    public VerificationResult verify(String email, String submittedCode, String clientIp) {
        String normalizedEmail = AdminUser.normalizeEmail(email);
        String clientIpKey = ClientIpKey.of(clientIp);
        loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_IP, clientIpKey);
        try {
            loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_2FA, normalizedEmail);
        } catch (TooManyAttemptsException twoFactorLocked) {
            loginAttemptTracker.undoAttempt(LockoutScope.ADMIN_IP, clientIpKey);
            throw twoFactorLocked;
        }

        AdminUser adminUser = findActiveAdmin(normalizedEmail);
        if (!adminUser.isTwoFactorEnabled()) {
            throw new BusinessException("two-factor-enrollment-required",
                    "Two-factor authentication must be enrolled first");
        }

        Instant now = clock.instant();
        String secret = secretCipher.decrypt(adminUser.getTotpSecretEnc());
        OptionalLong matchedStep = TotpHelper.verifyCode(secret, submittedCode, now,
                adminUser.getTotpLastUsedStep());
        if (matchedStep.isPresent()) {
            adminUser.recordTotpStep(matchedStep.getAsLong());
            adminUserRepository.saveAndFlush(adminUser);
        } else {
            List<StoredRecoveryCode> storedCodes = parseRecoveryCodes(adminUser.getRecoveryCodesJson());
            ConsumeResult consumed = RecoveryCodeHelper.consumeCode(storedCodes, submittedCode, now)
                    .orElseThrow(() -> new BusinessException("invalid-two-factor-code",
                            "Invalid verification code"));
            adminUser.updateRecoveryCodesJson(jsonMapper.writeValueAsString(consumed.updatedCodes()));
            adminUserRepository.saveAndFlush(adminUser);
            auditLogService.recordAuthenticationEvent(adminUser.getEmail(),
                    AuditLogService.ADMIN_2FA_RECOVERY_CODE_USED,
                    Map.of("remainingRecoveryCodes", consumed.remainingCount()));
        }

        loginAttemptTracker.clear(LockoutScope.ADMIN_2FA, normalizedEmail);
        loginAttemptTracker.undoAttempt(LockoutScope.ADMIN_IP, clientIpKey);
        auditLogService.recordAuthentication(adminUser.getEmail(), AuditLogService.ADMIN_LOGIN);

        Authentication fullAuth = buildFullAuthentication(adminUser.getEmail());
        return new VerificationResult(fullAuth, adminUserMapper.toResponse(adminUser));
    }

    private AdminUser findActiveAdmin(String email) {
        AdminUser adminUser = adminUserRepository.findByEmail(AdminUser.normalizeEmail(email))
                .orElseThrow(() -> new BusinessException("two-factor-user-unavailable",
                        "Admin user is not available"));
        if (!adminUser.isActive()) {
            throw new BusinessException("two-factor-user-unavailable", "Admin user is not available");
        }
        return adminUser;
    }

    private Authentication buildFullAuthentication(String email) {
        UserDetails userDetails = adminUserDetailsService.loadUserByUsername(email);
        return UsernamePasswordAuthenticationToken.authenticated(
                userDetails, null, userDetails.getAuthorities());
    }

    private List<StoredRecoveryCode> parseRecoveryCodes(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        return jsonMapper.readValue(json, STORED_CODES_TYPE);
    }
}
