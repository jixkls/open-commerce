package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.AdminUserFixtures;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.helper.TotpHelper;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.identity.service.AdminSessionInvalidator;
import org.opencommerce.shared.crypto.SecretCipher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminUserIT {

    private static final String SESSION_COOKIE = "SESSION";
    private static final String CSRF_COOKIE = "XSRF-TOKEN";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";
    private static final String PASSWORD = "correct-horse-battery";
    private static final String PROBLEM_PREFIX = "https://open-commerce.dev/problems/";
    private static final long FUTURE_TIMEOUT_SECONDS = 15;

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    AdminUserRepository adminUserRepository;

    @Autowired
    AdminSessionInvalidator sessionInvalidator;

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

    @Autowired
    PlatformTransactionManager transactionManager;

    private String adminEmail;
    private String secondAdminEmail;
    private String managerEmail;
    private String operatorEmail;

    @BeforeEach
    void setUp() {
        cleanSessionsAndLockouts();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        adminEmail = "admin-" + suffix + "@example.com";
        secondAdminEmail = "admin2-" + suffix + "@example.com";
        managerEmail = "manager-" + suffix + "@example.com";
        operatorEmail = "operator-" + suffix + "@example.com";
        String passwordHash = passwordEncoder.encode(PASSWORD);
        adminUserRepository.saveAndFlush(new AdminUser("Admin One", adminEmail, passwordHash, AdminRole.ADMIN));
        adminUserRepository.saveAndFlush(new AdminUser("Admin Two", secondAdminEmail, passwordHash, AdminRole.ADMIN));
        adminUserRepository.saveAndFlush(new AdminUser("Manager", managerEmail, passwordHash,
                AdminRole.MANAGER, Set.of(AdminModule.CATALOG, AdminModule.ORDERS)));
        adminUserRepository.saveAndFlush(new AdminUser("Operator", operatorEmail, passwordHash,
                AdminRole.OPERATOR, Set.of(AdminModule.CATALOG, AdminModule.COUPONS)));
    }

    @AfterEach
    void tearDown() {
        cleanSessionsAndLockouts();
        AdminUserFixtures.deleteWithoutAuditTrail(jdbc);
    }

    @Test
    void fullLifecycleAuditsAllFiveActionsWithoutSecretsAndClearsTwoFactorColumnsInDatabase() {
        Instant start = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Cookie adminSession = fullSession(adminEmail, enableTwoFactor(adminEmail));
        String csrfToken = csrfToken();
        String newEmail = "created-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";

        MvcTestResult created = mockMvc.post().uri("/api/admin/users")
                .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Nova Operadora","email":" %s ","password":"initial-secret-pass","role":"OPERATOR","modules":["ORDERS"]}
                        """.formatted(newEmail.toUpperCase()))
                .exchange();

        assertThat(created).hasStatus(201).bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.email").isEqualTo(newEmail);
            assertThat(json).extractingPath("$.twoFactorEnabled").isEqualTo(false);
            assertThat(json).extractingPath("$.active").isEqualTo(true);
            assertThat(json).doesNotHavePath("$.password");
            assertThat(json).doesNotHavePath("$.passwordHash");
        });
        UUID newId = UUID.fromString(readJson(created).get("id").asString());

        assertThat(login(newEmail, "initial-secret-pass")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("TWO_FACTOR_ENROLLMENT_REQUIRED");

        String enrolledSecret = enableTwoFactor(newEmail);
        assertThat(mockMvc.put().uri("/api/admin/users/{id}", newId)
                .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Nova Gerente","role":"MANAGER","modules":["ORDERS","CATALOG"]}
                        """))
                .hasStatusOk();

        assertThat(mockMvc.post().uri("/api/admin/users/{id}/2fa/reset", newId)
                .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatusOk()
                .bodyJson().extractingPath("$.twoFactorEnabled").isEqualTo(false);

        Map<String, Object> twoFactorCols = jdbc.sql("""
                SELECT totp_secret_enc, recovery_codes, totp_last_used_step
                FROM admin_user
                WHERE id = :id
                """).param("id", newId).query().singleRow();
        assertThat(twoFactorCols.get("totp_secret_enc")).isNull();
        assertThat(twoFactorCols.get("recovery_codes")).isNull();
        assertThat(twoFactorCols.get("totp_last_used_step")).isNull();

        assertThat(mockMvc.post().uri("/api/admin/users/{id}/deactivate", newId)
                .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatusOk();
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/activate", newId)
                .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatusOk();

        List<Map<String, Object>> auditRows = jdbc.sql("""
                SELECT action, coalesce(before_state::text, '') AS before_txt, coalesce(after_state::text, '') AS after_txt
                FROM audit_log
                WHERE occurred_at >= :start AND entity_id = :id
                """).param("start", Timestamp.from(start)).param("id", newId).query().listOfRows();

        assertThat(auditRows).extracting(row -> (String) row.get("action"))
                .containsExactlyInAnyOrder(
                        "ADMIN_USER_CREATED",
                        "ADMIN_USER_UPDATED",
                        "ADMIN_USER_2FA_RESET",
                        "ADMIN_USER_DEACTIVATED",
                        "ADMIN_USER_ACTIVATED");
        for (Map<String, Object> row : auditRows) {
            String combined = row.get("before_txt") + " " + row.get("after_txt");
            assertThat(combined)
                    .doesNotContain("initial-secret-pass")
                    .doesNotContain("$argon2id$")
                    .doesNotContain(enrolledSecret)
                    .doesNotContain("totpSecretEnc")
                    .doesNotContain("recoveryCodes");
        }
    }

    @Test
    void managerSeesOnlyOperatorsPreservesForeignModulesAndRejectsDiffOutsideOwnModules() {
        Cookie managerSession = fullSession(managerEmail, enableTwoFactor(managerEmail));
        UUID adminId = adminUserRepository.findByEmail(adminEmail).orElseThrow().getId();
        UUID operatorId = adminUserRepository.findByEmail(operatorEmail).orElseThrow().getId();

        assertThat(mockMvc.get().uri("/api/admin/users").cookie(managerSession))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items[*].role").asArray()
                .allSatisfy(role -> assertThat(role).isEqualTo("OPERATOR"));

        assertThat(mockMvc.get().uri("/api/admin/users").param("role", "ADMIN").cookie(managerSession))
                .hasStatus(403);
        assertThat(mockMvc.get().uri("/api/admin/users/{id}", adminId).cookie(managerSession))
                .hasStatus(403);

        String csrfToken = csrfToken();
        assertThat(mockMvc.put().uri("/api/admin/users/{id}", operatorId)
                .cookie(managerSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Operator","role":"OPERATOR","modules":["CATALOG"]}
                        """))
                .hasStatus(403);

        assertThat(mockMvc.put().uri("/api/admin/users/{id}", operatorId)
                .cookie(managerSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Operator","role":"OPERATOR","modules":["CATALOG","COUPONS","AUDIT"]}
                        """))
                .hasStatus(403);

        assertThat(mockMvc.put().uri("/api/admin/users/{id}", operatorId)
                .cookie(managerSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Operator Updated","role":"OPERATOR","modules":["CATALOG","COUPONS","ORDERS"]}
                        """))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.modules").asArray()
                .containsExactly("CATALOG", "ORDERS", "COUPONS");
    }

    @Test
    void deactivateRoleChangeModuleChangeAndTwoFactorResetInvalidateMultipleAndPendingSessions() {
        Cookie adminSession = fullSession(adminEmail, enableTwoFactor(adminEmail));
        UUID operatorId = adminUserRepository.findByEmail(operatorEmail).orElseThrow().getId();
        String operatorSecret = enableTwoFactor(operatorEmail);
        String csrfToken = csrfToken();

        Cookie fullSessionOne = fullSession(operatorEmail, operatorSecret);
        Cookie pendingSession = login(operatorEmail, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        assertThat(mockMvc.put().uri("/api/admin/users/{id}", operatorId)
                .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Operator","role":"OPERATOR","modules":["CATALOG"]}
                        """))
                .hasStatusOk();
        assertSessionInvalidated(fullSessionOne);
        assertSessionInvalidated(pendingSession);

        resetTotpLastUsedStep(operatorEmail);
        Cookie sessionForRole = fullSession(operatorEmail, operatorSecret);
        assertThat(mockMvc.put().uri("/api/admin/users/{id}", operatorId)
                .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Operator","role":"MANAGER","modules":["CATALOG"]}
                        """))
                .hasStatusOk();
        assertSessionInvalidated(sessionForRole);

        resetTotpLastUsedStep(operatorEmail);
        Cookie sessionForReset = fullSession(operatorEmail, operatorSecret);
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/2fa/reset", operatorId)
                .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatusOk()
                .bodyJson().extractingPath("$.twoFactorEnabled").isEqualTo(false);
        assertSessionInvalidated(sessionForReset);

        assertThat(login(operatorEmail, PASSWORD)).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("TWO_FACTOR_ENROLLMENT_REQUIRED");

        String newSecret = enableTwoFactor(operatorEmail);
        Cookie sessionForDeactivate = fullSession(operatorEmail, newSecret);
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/deactivate", operatorId)
                .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatusOk()
                .bodyJson().extractingPath("$.active").isEqualTo(false);
        assertSessionInvalidated(sessionForDeactivate);
        assertThat(login(operatorEmail, PASSWORD)).hasStatus(401);

        assertThat(mockMvc.post().uri("/api/admin/users/{id}/activate", operatorId)
                .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatusOk()
                .bodyJson().extractingPath("$.active").isEqualTo(true);
        assertThat(login(operatorEmail, PASSWORD)).hasStatusOk();
    }

    @Test
    void rollbackRestoresInvalidatedSessionsInSpringSession() {
        Cookie operatorSession = fullSession(operatorEmail, enableTwoFactor(operatorEmail));
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        tx.executeWithoutResult(status -> {
            sessionInvalidator.invalidateSessionsFor(operatorEmail);
            status.setRollbackOnly();
        });

        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(operatorSession))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("AUTHENTICATED");
    }

    @Test
    void concurrentMutualDeactivationLeavesExactlyOneActiveAdmin() throws Exception {
        withOnlyTwoActiveAdmins(() -> {
            Cookie firstSession = fullSession(adminEmail, enableTwoFactor(adminEmail));
            Cookie secondSession = fullSession(secondAdminEmail, enableTwoFactor(secondAdminEmail));
            UUID firstId = adminUserRepository.findByEmail(adminEmail).orElseThrow().getId();
            UUID secondId = adminUserRepository.findByEmail(secondAdminEmail).orElseThrow().getId();
            UUID firstLockedId = firstId.compareTo(secondId) <= 0 ? firstId : secondId;
            String csrfToken = csrfToken();

            List<MvcTestResult> results = runAfterRowLockBarrier(firstLockedId, 2, List.of(
                    () -> mockMvc.post().uri("/api/admin/users/{id}/deactivate", secondId)
                            .cookie(firstSession, new Cookie(CSRF_COOKIE, csrfToken))
                            .header(CSRF_HEADER, csrfToken).exchange(),
                    () -> mockMvc.post().uri("/api/admin/users/{id}/deactivate", firstId)
                            .cookie(secondSession, new Cookie(CSRF_COOKIE, csrfToken))
                            .header(CSRF_HEADER, csrfToken).exchange()));

            assertThat(results).extracting(r -> r.getResponse().getStatus()).containsExactlyInAnyOrder(200, 422);
            MvcTestResult rejected = results.stream()
                    .filter(r -> r.getResponse().getStatus() == 422).findFirst().orElseThrow();
            assertThat(readJson(rejected).get("type").asString()).isEqualTo(PROBLEM_PREFIX + "last-active-admin");
            assertThat(jdbc.sql("SELECT count(*) FROM admin_user WHERE role = 'ADMIN' AND active = true")
                    .query(Long.class).single()).isEqualTo(1L);
        });
    }

    @Test
    void concurrentDeactivationAndDemotionOnSameAdminReturns200And409() throws Exception {
        withOnlyTwoActiveAdmins(() -> {
            Cookie firstSession = fullSession(adminEmail, enableTwoFactor(adminEmail));
            UUID firstId = adminUserRepository.findByEmail(adminEmail).orElseThrow().getId();
            UUID secondId = adminUserRepository.findByEmail(secondAdminEmail).orElseThrow().getId();
            UUID firstLockedId = firstId.compareTo(secondId) <= 0 ? firstId : secondId;
            String csrfToken = csrfToken();

            List<MvcTestResult> results = runAfterRowLockBarrier(firstLockedId, 2, List.of(
                    () -> mockMvc.post().uri("/api/admin/users/{id}/deactivate", secondId)
                            .cookie(firstSession, new Cookie(CSRF_COOKIE, csrfToken))
                            .header(CSRF_HEADER, csrfToken).exchange(),
                    () -> mockMvc.put().uri("/api/admin/users/{id}", secondId)
                            .cookie(firstSession, new Cookie(CSRF_COOKIE, csrfToken))
                            .header(CSRF_HEADER, csrfToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"Admin Two","role":"MANAGER","modules":["ORDERS"]}
                                    """).exchange()));

            assertThat(results).extracting(r -> r.getResponse().getStatus()).containsExactlyInAnyOrder(200, 409);
            MvcTestResult conflict = results.stream()
                    .filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow();
            assertThat(readJson(conflict).get("type").asString()).isEqualTo(PROBLEM_PREFIX + "concurrent-modification");
        });
    }

    @Test
    void concurrentTwoFactorVerificationDuringDeactivationLeavesZeroSurvivingSessions() throws Exception {
        Cookie adminSession = fullSession(adminEmail, enableTwoFactor(adminEmail));
        String operatorSecret = enableTwoFactor(operatorEmail);
        UUID operatorId = adminUserRepository.findByEmail(operatorEmail).orElseThrow().getId();
        Cookie pendingSession = login(operatorEmail, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();
        String totpCode = TotpHelper.generateCode(operatorSecret, TotpHelper.timeStep(clock.instant()));

        List<MvcTestResult> results = runAfterRowLockBarrier(operatorId, 2, List.of(
                () -> mockMvc.post().uri("/api/admin/auth/2fa/verify")
                        .cookie(pendingSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\"}".formatted(totpCode))
                        .exchange(),
                () -> mockMvc.post().uri("/api/admin/users/{id}/deactivate", operatorId)
                        .cookie(adminSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                        .exchange()));

        MvcTestResult verifyResult = results.get(0);
        MvcTestResult deactivateResult = results.get(1);
        assertThat(deactivateResult).hasStatusOk();
        assertThat(verifyResult.getResponse().getStatus()).isIn(200, 401, 422);

        assertThat(jdbc.sql("SELECT count(*) FROM spring_session WHERE principal_name = :email")
                .param("email", operatorEmail).query(Long.class).single()).isZero();
        Cookie maybeNewCookie = verifyResult.getResponse().getCookie(SESSION_COOKIE);
        if (maybeNewCookie != null && !maybeNewCookie.getValue().isEmpty()) {
            assertSessionInvalidated(maybeNewCookie);
        }
        assertSessionInvalidated(pendingSession);
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private void withOnlyTwoActiveAdmins(ThrowingRunnable action) throws Exception {
        List<UUID> otherActiveAdmins = jdbc.sql("""
                SELECT id FROM admin_user WHERE role = 'ADMIN' AND active = true AND email NOT IN (:first, :second)
                """).param("first", adminEmail).param("second", secondAdminEmail).query(UUID.class).list();
        if (!otherActiveAdmins.isEmpty()) {
            jdbc.sql("UPDATE admin_user SET active = false WHERE id IN (:ids)")
                    .param("ids", otherActiveAdmins).update();
        }
        try {
            action.run();
        } finally {
            if (!otherActiveAdmins.isEmpty()) {
                jdbc.sql("UPDATE admin_user SET active = true WHERE id IN (:ids)")
                        .param("ids", otherActiveAdmins).update();
            }
        }
    }

    private List<MvcTestResult> runAfterRowLockBarrier(UUID lockedRowId, int expectedWaiters,
            List<Callable<MvcTestResult>> requests) throws Exception {
        CountDownLatch lockAcquired = new CountDownLatch(1);
        CountDownLatch releaseLock = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(requests.size() + 1)) {
            Future<?> lockHolder = pool.submit(() -> new TransactionTemplate(transactionManager)
                    .executeWithoutResult(status -> {
                        jdbc.sql("SELECT id FROM admin_user WHERE id = :id FOR UPDATE")
                                .param("id", lockedRowId).query(UUID.class).single();
                        lockAcquired.countDown();
                        try {
                            if (!releaseLock.await(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                                throw new IllegalStateException("Timed out waiting to release row lock");
                            }
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(interrupted);
                        }
                    }));
            assertThat(lockAcquired.await(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

            List<Future<MvcTestResult>> futures = requests.stream().map(pool::submit).toList();
            waitForLockWaiters(expectedWaiters);
            releaseLock.countDown();

            lockHolder.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            List<MvcTestResult> results = new ArrayList<>();
            for (Future<MvcTestResult> future : futures) {
                results.add(future.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return results;
        }
    }

    private void waitForLockWaiters(int expectedWaiters) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            long waiting = jdbc.sql("""
                    SELECT count(*) FROM pg_stat_activity
                    WHERE datname = current_database() AND wait_event_type = 'Lock'
                    """).query(Long.class).single();
            if (waiting >= expectedWaiters) {
                return;
            }
            Thread.sleep(25);
        }
        throw new IllegalStateException("Expected " + expectedWaiters + " sessions waiting on row lock");
    }

    private void assertSessionInvalidated(Cookie sessionCookie) {
        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("ANONYMOUS");
        assertThat(mockMvc.get().uri("/api/admin/users").cookie(sessionCookie))
                .hasStatus(401);
    }

    private void resetTotpLastUsedStep(String email) {
        jdbc.sql("UPDATE admin_user SET totp_last_used_step = :step WHERE email = :email")
                .param("step", TotpHelper.timeStep(clock.instant()) - 2)
                .param("email", email)
                .update();
    }

    private String enableTwoFactor(String email) {
        String secret = TotpHelper.generateSecret();
        AdminUser adminUser = adminUserRepository.findByEmail(email).orElseThrow();
        adminUser.enableTwoFactor(secretCipher.encrypt(secret), "[]", TotpHelper.timeStep(clock.instant()) - 2);
        adminUserRepository.saveAndFlush(adminUser);
        return secret;
    }

    private Cookie fullSession(String email, String secret) {
        Cookie pendingSession = login(email, PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();
        String code = TotpHelper.generateCode(secret, TotpHelper.timeStep(clock.instant()));
        MvcTestResult verified = mockMvc.post().uri("/api/admin/auth/2fa/verify")
                .cookie(pendingSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(code))
                .exchange();
        assertThat(verified).hasStatusOk();
        return verified.getResponse().getCookie(SESSION_COOKIE);
    }

    private MvcTestResult login(String email, String password) {
        String csrfToken = csrfToken();
        return mockMvc.post().uri("/api/admin/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password))
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .exchange();
    }

    private String csrfToken() {
        return mockMvc.get().uri("/api/admin/auth/session").exchange().getResponse().getCookie(CSRF_COOKIE).getValue();
    }

    private JsonNode readJson(MvcTestResult result) {
        return jsonMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private void cleanSessionsAndLockouts() {
        jdbc.sql("DELETE FROM spring_session").update();
        jdbc.sql("DELETE FROM login_lockout").update();
    }
}
