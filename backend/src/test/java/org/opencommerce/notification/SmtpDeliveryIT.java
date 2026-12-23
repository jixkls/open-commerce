package org.opencommerce.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.notification.dto.EmailLogView;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.repository.EmailLogRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.testcontainers.containers.GenericContainer;

@SpringBootTest(webEnvironment = WebEnvironment.NONE)
@Import(TestcontainersConfiguration.class)
class SmtpDeliveryIT {

    @Autowired
    EmailService emailService;

    @Autowired
    EmailLogRepository emailLogRepository;

    @Autowired
    GenericContainer<?> mailpitContainer;

    @Autowired
    JavaMailSender javaMailSender;

    @AfterEach
    void tearDown() {
        emailLogRepository.deleteAll();
    }

    @Test
    void testEmailReachesMailpitAndLogIsSent() {
        String recipient = "smtp-" + UUID.randomUUID() + "@example.com";

        EmailLogView emailLogView = emailService.send("TEST", recipient, "smtp-it:" + UUID.randomUUID());

        assertThat(emailLogView.status()).isEqualTo(EmailStatus.SENT);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            String messages = mailpitMessages();
            assertThat(messages).contains("E-mail de teste — open-commerce").contains(recipient);
        });
        assertThat(emailLogRepository.findById(emailLogView.id())).hasValueSatisfying(emailLog -> {
            assertThat(emailLog.getStatus()).isEqualTo(EmailStatus.SENT);
            assertThat(emailLog.getProviderId()).isNull();
        });
    }

    @Test
    void smtpTimeoutsFromApplicationYamlAreApplied() {
        Properties properties = ((JavaMailSenderImpl) javaMailSender).getJavaMailProperties();

        assertThat(properties)
                .containsEntry("mail.smtp.connectiontimeout", "5000")
                .containsEntry("mail.smtp.timeout", "10000")
                .containsEntry("mail.smtp.writetimeout", "10000");
    }

    private String mailpitMessages() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://" + mailpitContainer.getHost() + ":"
                + mailpitContainer.getMappedPort(8025) + "/api/v1/messages")).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body();
    }
}
