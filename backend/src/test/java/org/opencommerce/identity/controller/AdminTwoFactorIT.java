package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.AdminUserFixtures;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.helper.RecoveryCodeHelper;
import org.opencommerce.identity.helper.TotpHelper;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.shared.crypto.SecretCipher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminTwoFactorIT {

    private static final String SESSION_COOKIE = "SESSION";
    private static final String CSRF_COOKIE = "XSRF-TOKEN";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";
    private static final String EMAIL = "twofactor@example.com";
    private static final String PASSWORD = "correct-horse-battery";
    private static final String PROBLEM_PREFIX = "https://open-commerce.dev/problems/";

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    AdminUserRepository adminUserRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    SecretCipher secretCipher;

    @Autowired
    Clock clock;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void createAdmin() {
        cleanUp();
        AdminUserFixtures.ensure(adminUserRepository,
                new AdminUser("TwoFactor Admin", EMAIL, passwordEncoder.encode(PASSWORD), AdminRole.ADMIN));
        jdbc.sql("""
                UPDATE admin_user
                SET totp_secret_enc = NULL, recovery_codes = NULL, totp_last_used_step = NULL
                WHERE email = :email
                """).param("email", EMAIL).update();
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM spring_session").update();
        jdbc.sql("DELETE FROM login_lockout").update();
        AdminUserFixtures.deleteWithoutAuditTrail(jdbc);
    }

    @Test
    void enrollmentEncryptsSecretBlocksAdminBeforeCompletionAndAllowsRecoveryCodeOnce() {
        Instant start = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Cookie pendingSession = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        assertThat(mockMvc.get().uri("/api/admin/audit").cookie(pendingSession)).hasStatus(403);

        String csrfToken = csrfToken();
        MvcTestResult setup = mockMvc.post().uri("/api/admin/auth/2fa/setup")
                .cookie(pendingSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .exchange();
        assertThat(setup).hasStatusOk();
        JsonNode setupJson = readJson(setup);
        String secret = setupJson.get("secret").asString();
        assertThat(setupJson.get("otpauthUri").asString()).startsWith("otpauth://totp/");

        // Repeating setup on the same pending session returns the same secret instead of overwriting it.
        MvcTestResult repeatedSetup = mockMvc.post().uri("/api/admin/auth/2fa/setup")
                .cookie(pendingSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .exchange();
        assertThat(repeatedSetup).hasStatusOk();
        assertThat(readJson(repeatedSetup).get("secret").asString()).isEqualTo(secret);
        assertThat(readJson(repeatedSetup).get("otpauthUri").asString())
                .isEqualTo(setupJson.get("otpauthUri").asString());

        // Wrong code is rejected and leaves admin unenrolled.
        MvcTestResult badEnroll = mockMvc.post().uri("/api/admin/auth/2fa/enroll")
                .cookie(pendingSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"000000\"}")
                .exchange();
        assertThat(badEnroll).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "invalid-two-factor-code");

        long currentStep = TotpHelper.timeStep(clock.instant());
        String validCode = TotpHelper.generateCode(secret, currentStep);
        MvcTestResult enrolled = mockMvc.post().uri("/api/admin/auth/2fa/enroll")
                .cookie(pendingSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(validCode))
                .exchange();
        assertThat(enrolled).hasStatusOk();
        JsonNode enrolledJson = readJson(enrolled);
        assertThat(enrolledJson.get("recoveryCodes")).hasSize(8);
        String recoveryCode = enrolledJson.get("recoveryCodes").get(0).asString();

        Cookie fullSession = enrolled.getResponse().getCookie(SESSION_COOKIE);
        assertThat(fullSession.getValue()).isNotEqualTo(pendingSession.getValue());
        assertThat(mockMvc.get().uri("/api/admin/audit").cookie(fullSession)).hasStatusOk();
        assertSessionDoesNotContainPasswordHash();

        // Secret is encrypted and recovery codes are Argon2id-hashed in the database.
        String storedSecretEnc = jdbc.sql("SELECT totp_secret_enc FROM admin_user WHERE email = :email")
                .param("email", EMAIL).query(String.class).single();
        String storedRecoveryCodes = jdbc.sql("SELECT recovery_codes::text FROM admin_user WHERE email = :email")
                .param("email", EMAIL).query(String.class).single();
        assertThat(storedSecretEnc).isNotEqualTo(secret);
        assertThat(secretCipher.decrypt(storedSecretEnc)).isEqualTo(secret);
        assertThat(storedRecoveryCodes).doesNotContain(recoveryCode).contains("$argon2id$");

        // Second login requires 2FA verification.
        MvcTestResult secondLogin = login(EMAIL, PASSWORD);
        assertThat(secondLogin).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("TWO_FACTOR_VERIFICATION_REQUIRED");
        Cookie verifySession = secondLogin.getResponse().getCookie(SESSION_COOKIE);
        assertThat(mockMvc.get().uri("/api/admin/audit").cookie(verifySession)).hasStatus(403);

        // Replaying the exact same TOTP code used at enrollment is rejected.
        MvcTestResult replay = mockMvc.post().uri("/api/admin/auth/2fa/verify")
                .cookie(verifySession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(validCode))
                .exchange();
        assertThat(replay).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "invalid-two-factor-code");

        // Using a recovery code signs in, strips password credentials from session, and marks it single-use.
        MvcTestResult recovered = mockMvc.post().uri("/api/admin/auth/2fa/verify")
                .cookie(verifySession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(recoveryCode))
                .exchange();
        assertThat(recovered).hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/audit")
                .cookie(recovered.getResponse().getCookie(SESSION_COOKIE))).hasStatusOk();
        assertSessionDoesNotContainPasswordHash();

        // Reusing the same recovery code fails.
        Cookie thirdPending = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        MvcTestResult reusedRecovery = mockMvc.post().uri("/api/admin/auth/2fa/verify")
                .cookie(thirdPending, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(recoveryCode))
                .exchange();
        assertThat(reusedRecovery).hasStatus(422);

        List<String> actions = jdbc.sql("SELECT action FROM audit_log WHERE occurred_at >= :start")
                .param("start", Timestamp.from(start)).query(String.class).list();
        assertThat(actions).contains("ADMIN_2FA_ENROLLED", "ADMIN_2FA_RECOVERY_CODE_USED", "ADMIN_LOGIN");
    }

    @Test
    void staleEnrollmentSessionCannotOverwriteEnabledTwoFactor() {
        Cookie sessionA = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        Cookie sessionB = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();

        String secretA = readJson(mockMvc.post().uri("/api/admin/auth/2fa/setup")
                .cookie(sessionA, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .exchange()).get("secret").asString();
        String codeA = TotpHelper.generateCode(secretA, TotpHelper.timeStep(clock.instant()));

        assertThat(mockMvc.post().uri("/api/admin/auth/2fa/enroll")
                .cookie(sessionA, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(codeA)))
                .hasStatusOk();

        assertThat(mockMvc.post().uri("/api/admin/auth/2fa/setup")
                .cookie(sessionB, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "two-factor-already-enabled");
        assertThat(mockMvc.post().uri("/api/admin/auth/2fa/enroll")
                .cookie(sessionB, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(codeA)))
                .hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "two-factor-already-enabled");
    }

    @Test
    void recoveryCodeWorksEvenWhenTotpSecretCannotBeDecrypted() {
        var batch = RecoveryCodeHelper.generateBatch(passwordEncoder);
        AdminUser admin = adminUserRepository.findByEmail(EMAIL).orElseThrow();
        admin.enableTwoFactor("not-decryptable-with-current-key",
                jsonMapper.writeValueAsString(batch.storedCodes()), 1L);
        adminUserRepository.saveAndFlush(admin);

        Cookie verifySession = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();

        assertThat(mockMvc.post().uri("/api/admin/auth/2fa/verify")
                .cookie(verifySession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(batch.plaintextCodes().getFirst())))
                .hasStatusOk();
    }

    @Test
    void tenParallelInvalidVerifyRequestsDoNotExhaustPool() throws Exception {
        String secret = TotpHelper.generateSecret();
        AdminUser admin = adminUserRepository.findByEmail(EMAIL).orElseThrow();
        admin.enableTwoFactor(secretCipher.encrypt(secret), "[]", TotpHelper.timeStep(clock.instant()) - 2);
        adminUserRepository.saveAndFlush(admin);

        Cookie verifySession = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();
        Callable<Integer> invalidVerify = () -> mockMvc.post().uri("/api/admin/auth/2fa/verify")
                .cookie(verifySession, new Cookie(CSRF_COOKIE, csrfToken))
                .header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"000000\"}")
                .exchange().getResponse().getStatus();

        List<Integer> statuses = startTogether(Collections.nCopies(10, invalidVerify));

        assertThat(statuses).doesNotContain(500);
        assertThat(statuses.stream().filter(s -> s == 422).count()).isEqualTo(5);
        assertThat(statuses.stream().filter(s -> s == 429).count()).isEqualTo(5);
    }

    @Test
    void parallelVerifyWithTheSameTotpCodeAcceptsOnlyOne() throws Exception {
        String secret = TotpHelper.generateSecret();
        AdminUser admin = adminUserRepository.findByEmail(EMAIL).orElseThrow();
        admin.enableTwoFactor(secretCipher.encrypt(secret), "[]", TotpHelper.timeStep(clock.instant()) - 2);
        adminUserRepository.saveAndFlush(admin);

        Cookie firstSession = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        Cookie secondSession = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();
        String validCode = TotpHelper.generateCode(secret, TotpHelper.timeStep(clock.instant()));

        List<MvcTestResult> results = startTogether(List.of(
                () -> submitCode("/api/admin/auth/2fa/verify", firstSession, csrfToken, validCode),
                () -> submitCode("/api/admin/auth/2fa/verify", secondSession, csrfToken, validCode)));

        assertOneSucceededAndOneRejected(results, "invalid-two-factor-code");
    }

    @Test
    void parallelEnrollmentFromTwoSessionsEnablesTwoFactorOnlyOnce() throws Exception {
        Cookie firstSession = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        Cookie secondSession = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();
        String firstCode = TotpHelper.generateCode(setupSecret(firstSession, csrfToken),
                TotpHelper.timeStep(clock.instant()));
        String secondCode = TotpHelper.generateCode(setupSecret(secondSession, csrfToken),
                TotpHelper.timeStep(clock.instant()));

        List<MvcTestResult> results = startTogether(List.of(
                () -> submitCode("/api/admin/auth/2fa/enroll", firstSession, csrfToken, firstCode),
                () -> submitCode("/api/admin/auth/2fa/enroll", secondSession, csrfToken, secondCode)));

        assertOneSucceededAndOneRejected(results, "two-factor-already-enabled");
    }

    @Test
    void fiveWrongTwoFactorCodesLockVerification() {
        String secret = TotpHelper.generateSecret();
        AdminUser admin = adminUserRepository.findByEmail(EMAIL).orElseThrow();
        admin.enableTwoFactor(secretCipher.encrypt(secret), "[]", TotpHelper.timeStep(clock.instant()) - 2);
        adminUserRepository.saveAndFlush(admin);

        Cookie verifySession = login(EMAIL, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();

        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(mockMvc.post().uri("/api/admin/auth/2fa/verify")
                    .cookie(verifySession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"code\":\"000000\"}"))
                    .hasStatus(422);
        }

        String validCode = TotpHelper.generateCode(secret, TotpHelper.timeStep(clock.instant()));
        MvcTestResult locked = mockMvc.post().uri("/api/admin/auth/2fa/verify")
                .cookie(verifySession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(validCode))
                .exchange();

        assertThat(locked).hasStatus(429);
        assertThat(Long.parseLong(locked.getResponse().getHeader(HttpHeaders.RETRY_AFTER))).isBetween(1L, 60L);
    }

    private <T> List<T> startTogether(List<Callable<T>> requests) throws Exception {
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(requests.size())) {
            List<Future<T>> futures = requests.stream().map(request -> pool.submit(() -> {
                ready.countDown();
                start.await();
                return request.call();
            })).toList();
            ready.await();
            start.countDown();
            List<T> responses = new ArrayList<>();
            for (Future<T> future : futures) {
                responses.add(future.get());
            }
            return responses;
        }
    }

    private String setupSecret(Cookie session, String csrfToken) {
        return readJson(mockMvc.post().uri("/api/admin/auth/2fa/setup")
                .cookie(session, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .exchange()).get("secret").asString();
    }

    private MvcTestResult submitCode(String uri, Cookie session, String csrfToken, String code) {
        return mockMvc.post().uri(uri)
                .cookie(session, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(code))
                .exchange();
    }

    private void assertOneSucceededAndOneRejected(List<MvcTestResult> results, String problemType) {
        assertThat(results).extracting(result -> result.getResponse().getStatus())
                .containsExactlyInAnyOrder(200, 422);
        MvcTestResult rejected = results.stream()
                .filter(result -> result.getResponse().getStatus() == 422)
                .findFirst().orElseThrow();
        assertThat(rejected).bodyJson().extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + problemType);
    }

    private void assertSessionDoesNotContainPasswordHash() {
        List<byte[]> blobs = jdbc.sql("SELECT attribute_bytes FROM spring_session_attributes")
                .query(byte[].class).list();
        assertThat(blobs).isNotEmpty();
        assertThat(blobs).allSatisfy(bytes ->
                assertThat(new String(bytes, StandardCharsets.ISO_8859_1)).doesNotContain("$argon2id$"));
    }

    private String csrfToken() {
        return mockMvc.get().uri("/api/admin/auth/session").exchange().getResponse().getCookie(CSRF_COOKIE).getValue();
    }

    private MvcTestResult login(String email, String password) {
        String csrfToken = csrfToken();
        return mockMvc.post().uri("/api/admin/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password))
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .exchange();
    }

    private JsonNode readJson(MvcTestResult result) {
        return jsonMapper.readTree(result.getResponse().getContentAsByteArray());
    }
}
