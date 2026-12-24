package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Runs against a real embedded server, the only place where server.servlet.session.cookie.* is applied. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class AdminSessionCookieIT {

    private static final String OWNER_EMAIL = "cookie-owner@example.com";
    private static final String OWNER_PASSWORD = "correct-horse-battery";

    @LocalServerPort
    int port;

    @Autowired
    AdminUserRepository adminUserRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcClient jdbc;

    // The owner is kept: the login is recorded in audit_log, which references it with ON DELETE RESTRICT.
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
    void loginIssuesRestrictedSessionCookie() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        HttpResponse<String> session = client.send(HttpRequest.newBuilder(uri("/api/admin/auth/session")).build(),
                BodyHandlers.ofString());
        String csrfToken = cookieHeader(session, "XSRF-TOKEN").split(";")[0].substring("XSRF-TOKEN=".length());

        HttpResponse<String> login = client.send(HttpRequest.newBuilder(uri("/api/admin/auth/login"))
                .header("Content-Type", "application/json")
                .header("Cookie", "XSRF-TOKEN=" + csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .POST(BodyPublishers.ofString(
                        "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(OWNER_EMAIL, OWNER_PASSWORD)))
                .build(), BodyHandlers.ofString());

        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(cookieHeader(login, "OC_ADMIN_SESSION"))
                .contains("Path=/api/admin", "HttpOnly", "SameSite=Lax", "Secure");
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static String cookieHeader(HttpResponse<?> response, String cookieName) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(header -> header.startsWith(cookieName + "=")).findFirst().orElseThrow();
    }
}
