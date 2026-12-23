package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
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
    private static final String OWNER_EMAIL = "owner@example.com";
    private static final String OWNER_PASSWORD = "correct-horse-battery";
    private static final String INACTIVE_EMAIL = "inactive@example.com";
    private static final String PROBLEM_PREFIX = "https://open-commerce.dev/problems/";

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    AdminUserRepository adminUserRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcClient jdbc;

    // Admin users are created once and kept: audit_log references them with ON DELETE RESTRICT and is append-only.
    @BeforeEach
    void createUsers() {
        cleanUp();
        String passwordHash = passwordEncoder.encode(OWNER_PASSWORD);
        if (adminUserRepository.findByEmail(OWNER_EMAIL).isEmpty()) {
            adminUserRepository.saveAndFlush(new AdminUser("Owner", OWNER_EMAIL, passwordHash, AdminRole.OWNER));
        }
        if (adminUserRepository.findByEmail(INACTIVE_EMAIL).isEmpty()) {
            AdminUser inactiveUser = adminUserRepository.saveAndFlush(
                    new AdminUser("Inactive", INACTIVE_EMAIL, passwordHash, AdminRole.ADMIN));
            jdbc.sql("UPDATE admin_user SET active = false WHERE id = :id").param("id", inactiveUser.getId()).update();
        }
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM spring_session").update();
    }

    @Test
    void sessionWithoutLoginOmitsUserAndIssuesCsrfCookie() {
        MvcTestResult result = mockMvc.get().uri("/api/admin/auth/session").exchange();

        assertThat(result).hasStatusOk().bodyJson().doesNotHavePath("$.user");
        assertThat(result.getResponse().getCookie(CSRF_COOKIE)).isNotNull();
    }

    @Test
    void loginWithValidCredentialsReturnsUserAndStartsSession() {
        MvcTestResult result = login(OWNER_EMAIL, OWNER_PASSWORD, null);

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.email").isEqualTo(OWNER_EMAIL);
        assertThat(result).bodyJson().extractingPath("$.name").isEqualTo("Owner");
        assertThat(result).bodyJson().extractingPath("$.role").isEqualTo("OWNER");
        assertThat(result).bodyText().doesNotContain("password");

        Cookie sessionCookie = result.getResponse().getCookie(SESSION_COOKIE);
        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                .hasStatusOk().bodyJson().extractingPath("$.user.email").isEqualTo(OWNER_EMAIL);
        assertThat(jdbc.sql("SELECT principal_name FROM spring_session").query(String.class).list())
                .containsExactly(OWNER_EMAIL);
    }

    @Test
    void loginAcceptsEmailWithUppercaseAndSpaces() {
        MvcTestResult result = login("  OWNER@Example.COM ", OWNER_PASSWORD, null);

        assertThat(result).hasStatusOk().bodyJson().extractingPath("$.email").isEqualTo(OWNER_EMAIL);
    }

    @Test
    void wrongPasswordUnknownEmailAndInactiveUserGetTheSame401() {
        MvcTestResult wrongPassword = login(OWNER_EMAIL, "wrong-password", null);
        MvcTestResult unknownEmail = login("nobody@example.com", OWNER_PASSWORD, null);
        MvcTestResult inactiveUser = login(INACTIVE_EMAIL, OWNER_PASSWORD, null);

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
                .content(loginJson(OWNER_EMAIL, OWNER_PASSWORD)))
                .hasStatus(403);
    }

    @Test
    void blankOrInvalidLoginInputReturns400() {
        assertThat(login("", OWNER_PASSWORD, null)).hasStatus(400).bodyJson().extractingPath("$.errors").isNotNull();
        assertThat(login("not-an-email", OWNER_PASSWORD, null)).hasStatus(400)
                .bodyJson().extractingPath("$.errors").isNotNull();
        assertThat(login(OWNER_EMAIL, "", null)).hasStatus(400).bodyJson().extractingPath("$.errors").isNotNull();
    }

    @Test
    void storedPasswordIsArgon2idHash() {
        String storedHash = jdbc.sql("SELECT password_hash FROM admin_user WHERE email = :email")
                .param("email", OWNER_EMAIL).query(String.class).single();

        assertThat(storedHash).startsWith("$argon2id$");
    }

    @Test
    void loginAgainReplacesThePreviousSession() {
        Cookie firstSession = login(OWNER_EMAIL, OWNER_PASSWORD, null).getResponse().getCookie(SESSION_COOKIE);

        MvcTestResult secondLogin = login(OWNER_EMAIL, OWNER_PASSWORD, firstSession);

        assertThat(secondLogin).hasStatusOk();
        Cookie secondSession = secondLogin.getResponse().getCookie(SESSION_COOKIE);
        assertThat(secondSession).isNotNull();
        assertThat(secondSession.getValue()).isNotEqualTo(firstSession.getValue());
        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(firstSession))
                .hasStatusOk().bodyJson().doesNotHavePath("$.user");
        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(secondSession))
                .hasStatusOk().bodyJson().extractingPath("$.user.email").isEqualTo(OWNER_EMAIL);
    }

    @Test
    void logoutEndsTheSession() {
        Cookie sessionCookie = login(OWNER_EMAIL, OWNER_PASSWORD, null).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();

        MvcTestResult logout = mockMvc.post().uri("/api/admin/auth/logout")
                .cookie(sessionCookie, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken).exchange();

        assertThat(logout).hasStatus(204);
        assertThat(setCookieHeader(logout, SESSION_COOKIE)).contains("Max-Age=0");
        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                .hasStatusOk().bodyJson().doesNotHavePath("$.user");
        assertThat(mockMvc.post().uri("/api/admin/auth/logout")
                .cookie(sessionCookie, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatus(401);
        assertThat(jdbc.sql("SELECT count(*) FROM spring_session").query(Long.class).single()).isZero();
    }

    @Test
    void loginAndLogoutAreRecordedInTheAuditLog() {
        Instant start = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Cookie sessionCookie = login(OWNER_EMAIL, OWNER_PASSWORD, null).getResponse().getCookie(SESSION_COOKIE);
        String csrfToken = csrfToken();
        assertThat(auditActionsSince(start)).containsExactly("ADMIN_LOGIN");

        assertThat(mockMvc.post().uri("/api/admin/auth/logout")
                .cookie(sessionCookie, new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatus(204);

        assertThat(auditActionsSince(start)).containsExactlyInAnyOrder("ADMIN_LOGIN", "ADMIN_LOGOUT");
        UUID ownerId = adminUserRepository.findByEmail(OWNER_EMAIL).orElseThrow().getId();
        assertThat(jdbc.sql("""
                        SELECT DISTINCT admin_user_id FROM audit_log WHERE occurred_at >= :start
                        """)
                .param("start", Timestamp.from(start)).query(UUID.class).list())
                .containsExactly(ownerId);
        assertThat(jdbc.sql("""
                        SELECT DISTINCT entity_type || ':' || entity_id FROM audit_log WHERE occurred_at >= :start
                        """)
                .param("start", Timestamp.from(start)).query(String.class).list())
                .containsExactly("AdminUser:" + ownerId);
    }

    @Test
    void failedLoginsAreNotRecordedInTheAuditLog() {
        Instant start = Instant.now().truncatedTo(ChronoUnit.MICROS);

        assertThat(login(OWNER_EMAIL, "wrong-password", null)).hasStatus(401);
        assertThat(login("nobody@example.com", OWNER_PASSWORD, null)).hasStatus(401);
        assertThat(login(INACTIVE_EMAIL, OWNER_PASSWORD, null)).hasStatus(401);

        assertThat(auditActionsSince(start)).isEmpty();
    }

    @Test
    void deletedSessionCookieIsTreatedAsLoggedOut() {
        Cookie sessionCookie = login(OWNER_EMAIL, OWNER_PASSWORD, null).getResponse().getCookie(SESSION_COOKIE);
        jdbc.sql("DELETE FROM spring_session").update();

        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                .hasStatusOk().bodyJson().doesNotHavePath("$.user");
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
