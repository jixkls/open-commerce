package org.opencommerce.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.entity.EmailLog;
import org.opencommerce.notification.error.EmailDeliveryException;
import org.opencommerce.notification.integration.EmailSender;
import org.opencommerce.notification.integration.OutgoingEmail;
import org.opencommerce.notification.repository.EmailLogRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;

@SpringBootTest(
        webEnvironment = WebEnvironment.NONE,
        properties = {
                "opencommerce.events.resubmission.fixed-delay=200ms",
                "opencommerce.events.resubmission.failed-min-age=0s"
        })
@Import({TestcontainersConfiguration.class, EmailRetryIT.TestConfig.class})
class EmailRetryIT {

    record SendTestEmailEvent(String recipient, String idempotencyKey) {
    }

    /** Fails the first call of keys starting with "transient:" (retryable) and every call of "permanent:" keys. */
    static class FlakyEmailSender implements EmailSender {

        private final EmailSender smtpEmailSender;
        private final ConcurrentHashMap<String, AtomicInteger> calls = new ConcurrentHashMap<>();

        FlakyEmailSender(EmailSender smtpEmailSender) {
            this.smtpEmailSender = smtpEmailSender;
        }

        @Override
        public String send(OutgoingEmail email) {
            int call = calls.computeIfAbsent(email.idempotencyKey(), ignored -> new AtomicInteger()).incrementAndGet();
            if (email.idempotencyKey().startsWith("permanent:")) {
                throw new EmailDeliveryException("Mailbox does not exist", false, null);
            }
            if (email.idempotencyKey().startsWith("transient:") && call == 1) {
                throw new EmailDeliveryException("Simulated SMTP outage", true, null);
            }
            return smtpEmailSender.send(email);
        }

        int callsFor(String idempotencyKey) {
            AtomicInteger counter = calls.get(idempotencyKey);
            return counter == null ? 0 : counter.get();
        }
    }

    static class TestEmailListener {

        private final EmailService emailService;

        TestEmailListener(EmailService emailService) {
            this.emailService = emailService;
        }

        @ApplicationModuleListener
        void on(SendTestEmailEvent event) {
            emailService.send("TEST", event.recipient(), event.idempotencyKey());
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestConfig {

        @Bean
        @Primary
        FlakyEmailSender flakyEmailSender(@Qualifier("smtpEmailSender") EmailSender smtpEmailSender) {
            return new FlakyEmailSender(smtpEmailSender);
        }

        @Bean
        TestEmailListener testEmailListener(EmailService emailService) {
            return new TestEmailListener(emailService);
        }
    }

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    FlakyEmailSender flakyEmailSender;

    @Autowired
    EmailLogRepository emailLogRepository;

    @Autowired
    GenericContainer<?> mailpitContainer;

    @AfterEach
    void tearDown() {
        emailLogRepository.deleteAll();
    }

    @Test
    void transientFailureIsRetriedIntoOneSentRecord() {
        String recipient = "retry-" + UUID.randomUUID() + "@example.com";
        String idempotencyKey = "transient:" + UUID.randomUUID();

        transactions.executeWithoutResult(
                status -> events.publishEvent(new SendTestEmailEvent(recipient, idempotencyKey)));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(emailLogRepository.countByIdempotencyKeyStartingWith(idempotencyKey)).isEqualTo(1);
            EmailLog emailLog = emailLogRepository.findByIdempotencyKey(idempotencyKey).orElseThrow();
            assertThat(emailLog.getStatus()).isEqualTo(EmailStatus.SENT);
            assertThat(flakyEmailSender.callsFor(idempotencyKey)).isEqualTo(2);
            assertThat(countMailpitMessagesTo(recipient)).isEqualTo(1);
        });
    }

    @Test
    void permanentFailureIsRecordedAndNotRetried() {
        String recipient = "permanent-" + UUID.randomUUID() + "@example.com";
        String idempotencyKey = "permanent:" + UUID.randomUUID();

        transactions.executeWithoutResult(
                status -> events.publishEvent(new SendTestEmailEvent(recipient, idempotencyKey)));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            EmailLog emailLog = emailLogRepository.findByIdempotencyKey(idempotencyKey).orElseThrow();
            assertThat(emailLog.getStatus()).isEqualTo(EmailStatus.FAILED);
            assertThat(emailLog.getErrorMessage()).isEqualTo("Mailbox does not exist");
        });
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3))
                .untilAsserted(() -> assertThat(flakyEmailSender.callsFor(idempotencyKey)).isEqualTo(1));
    }

    private int countMailpitMessagesTo(String recipient) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://" + mailpitContainer.getHost() + ":"
                + mailpitContainer.getMappedPort(8025) + "/api/v1/messages")).build();
        String body = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body();
        return body.split(java.util.regex.Pattern.quote(recipient), -1).length - 1;
    }
}
