package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Forwarded headers are handled by the embedded server, so this needs a real one. The test client plays the trusted
 * reverse proxy: it appends the address it saw (203.0.113.7) after whatever the visitor had written.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class AdminLoginClientIpIT {

    private static final String REAL_CLIENT_IP = "203.0.113.7";

    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    @AfterEach
    void cleanLockouts() {
        jdbc.sql("DELETE FROM login_lockout").update();
    }

    @Test
    void forgedForwardedHeadersDoNotEscapeTheIpLock() throws Exception {
        for (int attempt = 1; attempt <= 3; attempt++) {
            assertThat(login(attempt, false)).isEqualTo(401);
        }
        assertThat(login(4, true)).isEqualTo(401);
        String ipRows = "SELECT scope_key || '=' || failed_attempts FROM login_lockout WHERE scope_type = 'ADMIN_IP'";
        assertThat(jdbc.sql(ipRows)
                .query(String.class).list()).containsExactly(REAL_CLIENT_IP + "=4");

        jdbc.sql("UPDATE login_lockout SET failed_attempts = 19 WHERE scope_type = 'ADMIN_IP'").update();
        assertThat(login(5, false)).isEqualTo(401);

        assertThat(login(6, false)).isEqualTo(429);
        assertThat(login(7, true)).isEqualTo(429);
    }

    /** Every attempt uses another e-mail and another forged address. */
    private int login(int attempt, boolean withForwardedHeader) throws IOException, InterruptedException {
        HttpResponse<String> session = client.send(HttpRequest.newBuilder(uri("/api/admin/auth/session")).build(),
                BodyHandlers.ofString());
        String csrfToken = session.headers().allValues("Set-Cookie").stream()
                .filter(header -> header.startsWith("XSRF-TOKEN=")).findFirst().orElseThrow()
                .split(";")[0].substring("XSRF-TOKEN=".length());

        HttpRequest.Builder request = HttpRequest.newBuilder(uri("/api/admin/auth/login"))
                .header("Content-Type", "application/json")
                .header("Cookie", "XSRF-TOKEN=" + csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .header("X-Forwarded-For", "198.51.100." + attempt + ", " + REAL_CLIENT_IP)
                .POST(BodyPublishers.ofString(
                        "{\"email\":\"guess-%d@example.com\",\"password\":\"wrong-password\"}".formatted(attempt)));
        if (withForwardedHeader) {
            request.header("Forwarded", "for=192.0.2." + attempt);
        }
        return client.send(request.build(), BodyHandlers.ofString()).statusCode();
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
