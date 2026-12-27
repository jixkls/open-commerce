package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminAuthIT {

    // MockMvc has no embedded web server, so Spring Boot does not apply server.servlet.session.cookie.* here
    // (name OC_ADMIN_SESSION, path, flags); AdminSessionCookieIT covers those against a real server.
    private static final String SESSION_COOKIE = "SESSION";
    private static final String CSRF_COOKIE = "XSRF-TOKEN";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";
    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String ADMIN_PASSWORD = "correct-horse-battery";
    private static final String MANAGER_EMAIL = "manager@example.com";
    private static final String INACTIVE_EMAIL = "inactive@example.com";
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
    JdbcClient jdbc;

    @BeforeEach
    void createUsers() {
        cleanUp();
        String passwordHash = passwordEncoder.encode(ADMIN_PASSWORD);
        AdminUserFixtures.ensure(adminUserRepository,
                new AdminUser("Admin", ADMIN_EMAIL, passwordHash, AdminRole.ADMIN));
        AdminUserFixtures.ensure(adminUserRepository, new AdminUser("Manager", MANAGER_EMAIL, passwordHash,
                AdminRole.MANAGER, Set.of(AdminModule.CATALOG, AdminModule.ORDERS)));
        AdminUser inactiveUser = adminUserRepository.saveAndFlush(
                new AdminUser("Inactive", INACTIVE_EMAIL, passwordHash, AdminRole.ADMIN));
        jdbc.sql("UPDATE admin_user SET active = false WHERE id = :id").param("id", inactiveUser.getId()).update();
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM spring_session").update();
        jdbc.sql("DELETE FROM login_lockout").update();
        AdminUserFixtures.deleteWithoutAuditTrail(jdbc);
    }

    @Test
    void sessionWithoutLoginOmitsUserAndIssuesCsrfCookie() {
        MvcTestResult result = mockMvc.get().uri("/api/admin/auth/session").exchange();

        assertThat(result).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.status").isEqualTo("ANONYMOUS");
            assertThat(json).doesNotHavePath("$.user");
        });
        assertThat(result.getResponse().getCookie(CSRF_COOKIE)).isNotNull();
    }

    @Test
    void loginWithoutTwoFactorStartsPendingEnrollmentSession() {
        MvcTestResult result = login(ADMIN_EMAIL, ADMIN_PASSWORD, null);

        assertThat(result).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.status").isEqualTo("TWO_FACTOR_ENROLLMENT_REQUIRED");
            assertThat(json).extractingPath("$.pendingEmail").isEqualTo(ADMIN_EMAIL);
            assertThat(json).doesNotHavePath("$.user");
        });
        assertThat(result).bodyText().doesNotContain("password");

        Cookie sessionCookie = result.getResponse().getCookie(SESSION_COOKIE);
        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    assertThat(json).extractingPath("$.status").isEqualTo("TWO_FACTOR_ENROLLMENT_REQUIRED");
                    assertThat(json).extractingPath("$.pendingEmail").isEqualTo(ADMIN_EMAIL);
                    assertThat(json).doesNotHavePath("$.user");
                });
        assertThat(jdbc.sql("SELECT principal_name FROM spring_session").query(String.class).list())
                .containsExactly(ADMIN_EMAIL);
    }

    @Test
    void loginWithTwoFactorCompletesIntoFullSessionWithRoleModules() {
        String secret = enableTwoFactor(ADMIN_EMAIL);
        Cookie sessionCookie = verifyIntoFullSession(ADMIN_EMAIL, ADMIN_PASSWORD, secret);

        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    assertThat(json).extractingPath("$.status").isEqualTo("AUTHENTICATED");
                    assertThat(json).extractingPath("$.user.email").isEqualTo(ADMIN_EMAIL);
                    assertThat(json).extractingPath("$.user.modules").asArray()
                            .containsExactly("CATALOG", "ORDERS", "CUSTOMERS", "COUPONS", "CONTENT",
                                    "EMAILS", "AUDIT", "INTEGRATIONS", "MERCADO_LIVRE");
                });
    }

    @Test
    void loginWithManagerReturnsOnlyGrantedModulesAfterTwoFactor() {
        String secret = enableTwoFactor(MANAGER_EMAIL);
        Cookie sessionCookie = verifyIntoFullSession(MANAGER_EMAIL, ADMIN_PASSWORD, secret);

        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    assertThat(json).extractingPath("$.status").isEqualTo("AUTHENTICATED");
                    assertThat(json).extractingPath("$.user.role").isEqualTo("MANAGER");
                    assertThat(json).extractingPath("$.user.modules").asArray()
                            .containsExactly("CATALOG", "ORDERS");
                });
    }

    @Test
    void loginAcceptsEmailWithUppercaseAndSpaces() {
        MvcTestResult result = login("  ADMIN@Example.COM ", ADMIN_PASSWORD, null);

        assertThat(result).hasStatusOk().bodyJson().extractingPath("$.pendingEmail").isEqualTo(ADMIN_EMAIL);
    }

    @Test
    void wrongPasswordUnknownEmailAndInactiveUserGetTheSame401() {
        MvcTestResult wrongPassword = login(ADMIN_EMAIL, "wrong-password", null);
        MvcTestResult unknownEmail = login("nobody@example.com", ADMIN_PASSWORD, null);
        MvcTestResult inactiveUser = login(INACTIVE_EMAIL, ADMIN_PASSWORD, null);

        assertThat(wrongPassword).hasStatus(401).bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "invalid-credentials");
        String expectedBody = bodyOf(wrongPassword);
        assertThat(unknownEmail).hasStatus(401);
        assertThat(inactiveUser).hasStatus(401);
        assertThat(bodyOf(unknownEmail)).isEqualTo(expectedBody);
        assertThat(bodyOf(inactiveUser)).isEqualTo(expectedBody);
        assertThat(jdbc.sql("SELECT count(*) FROM spring_session").query(Long.class).single()).isZero();
    }

    @Test
    void loginWithoutCsrfTokenIsForbidden() {
        assertThat(mockMvc.post().uri("/api/admin/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(loginJson(ADMIN_EMAIL, ADMIN_PASSWORD)))
                .hasStatus(403);
    }

    @Test
    void blankOrInvalidLoginInputReturns400() {
        assertThat(login("", ADMIN_PASSWORD, null)).hasStatus(400).bodyJson().extractingPath("$.errors").isNotNull();
        assertThat(login("not-an-email", ADMIN_PASSWORD, null)).hasStatus(400)
                .bodyJson().extractingPath("$.errors").isNotNull();
        assertThat(login(ADMIN_EMAIL, "", null)).hasStatus(400).bodyJson().extractingPath("$.errors").isNotNull();
    }

    @Test
    void storedPasswordIsArgon2idHash() {
        String storedHash = jdbc.sql("SELECT password_hash FROM admin_user WHERE email = :email")
                .param("email", ADMIN_EMAIL).query(String.class).single();

        assertThat(storedHash).startsWith("$argon2id$");
    }

    @Test
    void loginAgainReplacesThePreviousSession() {
        Cookie firstSession = login(ADMIN_EMAIL, ADMIN_PASSWORD, null).getResponse().getCookie(SESSION_COOKIE);

        MvcTestResult secondLogin = login(ADMIN_EMAIL, ADMIN_PASSWORD, firstSession);

        assertThat(secondLogin).hasStatusOk();
        Cookie secondSession = secondLogin.getResponse().getCookie(SESSION_COOKIE);
        assertThat(secondSession).isNotNull();
        assertThat(secondSession.getValue()).isNotEqualTo(firstSession.getValue());
        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(firstSession))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("ANONYMOUS");
        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(secondSession))
                .hasStatusOk().bodyJson().extractingPath("$.pendingEmail").isEqualTo(ADMIN_EMAIL);
    }

    @Test
    void logoutEndsTheSession() {
        Cookie sessionCookie = login(ADMIN_EMAIL, ADMIN_PASSWORD, null).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();

        MvcTestResult logout = mockMvc.post().uri("/api/admin/auth/logout")
                .cookie(sessionCookie, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken).exchange();

        assertThat(logout).hasStatus(204);
        assertThat(setCookieHeader(logout, SESSION_COOKIE)).contains("Max-Age=0");
        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("ANONYMOUS");
        assertThat(mockMvc.post().uri("/api/admin/auth/logout")
                .cookie(sessionCookie, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatus(401);
        assertThat(jdbc.sql("SELECT count(*) FROM spring_session").query(Long.class).single()).isZero();
    }

    @Test
    void loginAndLogoutAreRecordedInTheAuditLogOnlyAfterFullAuthentication() {
        String secret = enableTwoFactor(ADMIN_EMAIL);
        Instant start = Instant.now().truncatedTo(ChronoUnit.MICROS);

        Cookie pendingSession = login(ADMIN_EMAIL, ADMIN_PASSWORD, null).getResponse().getCookie(SESSION_COOKIE);
        assertThat(auditActionsSince(start)).isEmpty();

        String csrfToken = csrfToken();
        String code = TotpHelper.generateCode(secret, TotpHelper.timeStep(clock.instant()));
        MvcTestResult verified = mockMvc.post().uri("/api/admin/auth/2fa/verify")
                .cookie(pendingSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(code))
                .exchange();
        assertThat(verified).hasStatusOk();
        assertThat(auditActionsSince(start)).containsExactly("ADMIN_LOGIN");

        Cookie fullSession = verified.getResponse().getCookie(SESSION_COOKIE);
        assertThat(mockMvc.post().uri("/api/admin/auth/logout")
                .cookie(fullSession, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatus(204);

        assertThat(auditActionsSince(start)).containsExactlyInAnyOrder("ADMIN_LOGIN", "ADMIN_LOGOUT");
        UUID adminId = adminUserRepository.findByEmail(ADMIN_EMAIL).orElseThrow().getId();
        assertThat(jdbc.sql("""
                        SELECT DISTINCT admin_user_id FROM audit_log WHERE occurred_at >= :start
                        """)
                .param("start", Timestamp.from(start)).query(UUID.class).list())
                .containsExactly(adminId);
        assertThat(jdbc.sql("""
                        SELECT DISTINCT entity_type || ':' || entity_id FROM audit_log WHERE occurred_at >= :start
                        """)
                .param("start", Timestamp.from(start)).query(String.class).list())
                .containsExactly("AdminUser:" + adminId);
    }

    @Test
    void logoutEndsTheSessionEvenWhenItCannotBeAudited() {
        String secret = enableTwoFactor(MANAGER_EMAIL);
        Cookie sessionCookie = verifyIntoFullSession(MANAGER_EMAIL, ADMIN_PASSWORD, secret);
        String csrfToken = csrfToken();
        String renamedEmail = "renamed-" + MANAGER_EMAIL;
        changeEmail(MANAGER_EMAIL, renamedEmail);
        try {
            assertThat(mockMvc.post().uri("/api/admin/auth/logout")
                    .cookie(sessionCookie, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                    .hasStatus(204);
            assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                    .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("ANONYMOUS");
        } finally {
            changeEmail(renamedEmail, MANAGER_EMAIL);
        }
    }

    @Test
    void failedLoginsAreNotRecordedInTheAuditLog() {
        Instant start = Instant.now().truncatedTo(ChronoUnit.MICROS);

        assertThat(login(ADMIN_EMAIL, "wrong-password", null)).hasStatus(401);
        assertThat(login("nobody@example.com", ADMIN_PASSWORD, null)).hasStatus(401);
        assertThat(login(INACTIVE_EMAIL, ADMIN_PASSWORD, null)).hasStatus(401);

        assertThat(auditActionsSince(start)).isEmpty();
    }

    @Test
    void deletedSessionCookieIsTreatedAsLoggedOut() {
        Cookie sessionCookie = login(ADMIN_EMAIL, ADMIN_PASSWORD, null).getResponse().getCookie(SESSION_COOKIE);
        jdbc.sql("DELETE FROM spring_session").update();

        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("ANONYMOUS");
    }

    private String enableTwoFactor(String email) {
        String secret = TotpHelper.generateSecret();
        AdminUser adminUser = adminUserRepository.findByEmail(email).orElseThrow();
        adminUser.enableTwoFactor(secretCipher.encrypt(secret), "[]", TotpHelper.timeStep(clock.instant()) - 2);
        adminUserRepository.saveAndFlush(adminUser);
        return secret;
    }

    private Cookie verifyIntoFullSession(String email, String password, String secret) {
        Cookie pendingSession = login(email, password, null).getResponse().getCookie(SESSION_COOKIE);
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

    private void changeEmail(String from, String to) {
        jdbc.sql("UPDATE admin_user SET email = :to WHERE email = :from").param("to", to).param("from", from).update();
    }

    private List<String> auditActionsSince(Instant start) {
        return jdbc.sql("SELECT action FROM audit_log WHERE occurred_at >= :start")
                .param("start", Timestamp.from(start))
                .query(String.class)
                .list();
    }

    private String csrfToken() {
        return mockMvc.get().uri("/api/admin/auth/session").exchange().getResponse().getCookie(CSRF_COOKIE).getValue();
    }

    private MvcTestResult login(String email, String password, Cookie sessionCookie) {
        String csrfToken = csrfToken();
        var request = mockMvc.post().uri("/api/admin/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(loginJson(email, password))
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken);
        if (sessionCookie != null) {
            request.cookie(sessionCookie);
        }
        return request.exchange();
    }

    private static String loginJson(String email, String password) {
        return "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password);
    }

    private static String bodyOf(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static String setCookieHeader(MvcTestResult result, String cookieName) {
        return result.getResponse().getHeaders(HttpHeaders.SET_COOKIE).stream()
                .filter(header -> header.startsWith(cookieName + "=")).findFirst().orElseThrow();
    }
}
