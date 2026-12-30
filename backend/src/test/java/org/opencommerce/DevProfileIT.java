package org.opencommerce;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.containers.GenericContainer;

/**
 * Proves the {@code dev} profile itself: its MAILPIT_* placeholders resolve to a real Mailpit,
 * and the application (including the mail health check) comes up healthy.
 */
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
class DevProfileIT {

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    JavaMailSender mailSender;

    @Autowired
    GenericContainer<?> mailpitContainer;

    @Autowired
    ConfigurableEnvironment environment;

    @Test
    void devProfileHealthIsUp() {
        assertThat(mockMvc.get().uri("/actuator/health"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("UP");
    }

    @Autowired
    AdminUserRepository adminUserRepository;

    @Test
    void devProfileCreatesTheDevelopmentAdmin() {
        assertThat(adminUserRepository.findByEmail("admin@example.com"))
                .get()
                .extracting("role")
                .isEqualTo(AdminRole.ADMIN);
    }

    @Test
    void devProfileDefinesItsOwnMailHostAndPort() {
        PropertySource<?> devProfileSource = environment.getPropertySources().stream()
                .filter(propertySource -> propertySource.getName().contains("application-dev.yml"))
                .findFirst()
                .orElseThrow();

        assertThat(devProfileSource.containsProperty("spring.mail.host")).isTrue();
        assertThat(devProfileSource.containsProperty("spring.mail.port")).isTrue();
    }

    @Test
    void devProfileDeliversMailToMailpit() throws Exception {
        String subject = "dev-profile-" + UUID.randomUUID();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("store@example.com");
        message.setTo("customer@example.com");
        message.setSubject(subject);
        message.setText("Hello from the dev profile");

        mailSender.send(message);

        assertThat(awaitMessagesContaining(subject)).contains(subject);
    }

    private String awaitMessagesContaining(String subject) throws Exception {
        HttpClient httpClient = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://" + mailpitContainer.getHost() + ":" + mailpitContainer.getMappedPort(8025) + "/api/v1/messages"))
                .build();
        String body = "";
        for (int attempt = 0; attempt < 20; attempt++) {
            body = httpClient.send(request, HttpResponse.BodyHandlers.ofString()).body();
            if (body.contains(subject)) {
                return body;
            }
            Thread.sleep(Duration.ofMillis(250));
        }
        return body;
    }
}
