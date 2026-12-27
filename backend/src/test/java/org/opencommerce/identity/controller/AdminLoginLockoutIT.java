package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.AdminUserFixtures;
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
class AdminLoginLockoutIT {

    private static final String SESSION_COOKIE = "SESSION";
    private static final String CSRF_COOKIE = "XSRF-TOKEN";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";
    private static final String OWNER_EMAIL = "lockout-owner@example.com";
    private static final String UNKNOWN_EMAIL = "nobody@example.com";
    private static final String OWNER_PASSWORD = "correct-horse-battery";

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    AdminUserRepository adminUserRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void createAdmin() {
        cleanUp();
        AdminUserFixtures.ensure(adminUserRepository,
                new AdminUser("Admin", OWNER_EMAIL, passwordEncoder.encode(OWNER_PASSWORD), AdminRole.ADMIN));
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM spring_session").update();
        jdbc.sql("DELETE FROM login_lockout").update();
        AdminUserFixtures.deleteWithoutAuditTrail(jdbc);
    }

    @Test
    void fiveWrongPasswordsLockEvenTheRightOne() {
        failTimes(OWNER_EMAIL, 5);

        MvcTestResult result = login(OWNER_EMAIL, OWNER_PASSWORD);

        assertThat(result).hasStatus(429);
        assertThat(retryAfterSeconds(result)).isBetween(1L, 60L);
        assertThat(jdbc.sql("SELECT count(*) FROM spring_session").query(Long.class).single()).isZero();
    }

    @Test
    void unknownEmailBehavesLikeAnExistingOne() {
        failTimes(OWNER_EMAIL, 5);
        failTimes(UNKNOWN_EMAIL, 5);

        MvcTestResult existing = login(OWNER_EMAIL, OWNER_PASSWORD);
        MvcTestResult unknown = login(UNKNOWN_EMAIL, OWNER_PASSWORD);

        assertThat(existing).hasStatus(429);
        assertThat(unknown).hasStatus(429);
        assertThat(retryAfterSeconds(existing)).isBetween(1L, 60L);
        assertThat(retryAfterSeconds(unknown)).isBetween(1L, 60L);
        assertThat(bodyOf(unknown)).isEqualTo(bodyOf(existing));
    }

    @Test
    void afterTheLockExpiresTheRightPasswordWorksAndClearsTheCount() {
        failTimes(OWNER_EMAIL, 5);
        expireEmailLock();

        assertThat(login(OWNER_EMAIL, OWNER_PASSWORD)).hasStatusOk();

        assertThat(failedAttempts("ADMIN_EMAIL")).isZero();
    }

    @Test
    void oneMoreFailureAfterExpiryLocksForTwoMinutes() {
        failTimes(OWNER_EMAIL, 5);
        expireEmailLock();
        failTimes(OWNER_EMAIL, 1);

        MvcTestResult result = login(OWNER_EMAIL, OWNER_PASSWORD);

        assertThat(result).hasStatus(429);
        assertThat(retryAfterSeconds(result)).isBetween(61L, 120L);
    }

    @Test
    void successDoesNotClearTheOtherFailuresOfTheIp() {
        failTimes("first@example.com", 1);
        failTimes("second@example.com", 1);
        failTimes(OWNER_EMAIL, 1);

        assertThat(login(OWNER_EMAIL, OWNER_PASSWORD)).hasStatusOk();

        assertThat(failedAttempts("ADMIN_IP")).isEqualTo(3);
    }

    @Test
    void twentyFailuresOverDifferentEmailsLockTheIpForAnyEmail() {
        for (int attempt = 0; attempt < 20; attempt++) {
            failTimes("guess-" + attempt + "@example.com", 1);
        }

        MvcTestResult result = login(OWNER_EMAIL, OWNER_PASSWORD);

        assertThat(result).hasStatus(429);
        assertThat(retryAfterSeconds(result)).isBetween(1L, 60L);
    }

    @Test
    void attemptsRefusedByTheEmailLockDoNotCountOnTheIp() {
        failTimes(OWNER_EMAIL, 5);

        for (int attempt = 0; attempt < 20; attempt++) {
            assertThat(login(OWNER_EMAIL, OWNER_PASSWORD)).hasStatus(429);
        }

        assertThat(failedAttempts("ADMIN_IP")).isEqualTo(5);
        assertThat(login(UNKNOWN_EMAIL, "wrong-password")).hasStatus(401);
    }

    @Test
    void openSessionKeepsWorkingWhileItsAccountIsLocked() {
        Cookie sessionCookie = login(OWNER_EMAIL, OWNER_PASSWORD).getResponse().getCookie(SESSION_COOKIE);
        failTimes(OWNER_EMAIL, 5);
        assertThat(login(OWNER_EMAIL, OWNER_PASSWORD)).hasStatus(429);

        assertThat(mockMvc.get().uri("/api/admin/auth/session").cookie(sessionCookie))
                .hasStatusOk().bodyJson().extractingPath("$.pendingEmail").isEqualTo(OWNER_EMAIL);
    }

    private void failTimes(String email, int times) {
        for (int attempt = 0; attempt < times; attempt++) {
            assertThat(login(email, "wrong-password")).hasStatus(401);
        }
    }

    private void expireEmailLock() {
        jdbc.sql("UPDATE login_lockout SET locked_until = now() - interval '1 second' WHERE scope_type = 'ADMIN_EMAIL'")
                .update();
    }

    private int failedAttempts(String scopeType) {
        String sql = "SELECT failed_attempts FROM login_lockout WHERE scope_type = :scopeType"
                + " AND scope_key IN (:ownerEmail, '127.0.0.1')";
        return jdbc.sql(sql).param("scopeType", scopeType).param("ownerEmail", OWNER_EMAIL)
                .query(Integer.class).single();
    }

    private MvcTestResult login(String email, String password) {
        String csrfToken = mockMvc.get().uri("/api/admin/auth/session").exchange()
                .getResponse().getCookie(CSRF_COOKIE).getValue();
        return mockMvc.post().uri("/api/admin/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password))
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .exchange();
    }

    private static long retryAfterSeconds(MvcTestResult result) {
        return Long.parseLong(result.getResponse().getHeader(HttpHeaders.RETRY_AFTER));
    }

    private static String bodyOf(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
