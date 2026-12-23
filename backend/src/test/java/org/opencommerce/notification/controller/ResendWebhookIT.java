package org.opencommerce.notification.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.entity.EmailLog;
import org.opencommerce.notification.repository.EmailLogRepository;
import org.opencommerce.shared.webhook.WebhookReceiptRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest(
        webEnvironment = WebEnvironment.MOCK,
        properties = {
                "opencommerce.email.provider=smtp",
                "opencommerce.email.resend.webhook-secret=" + ResendWebhookIT.SECRET,
                "opencommerce.events.resubmission.fixed-delay=200ms",
                "opencommerce.events.resubmission.failed-min-age=0s"
        })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ResendWebhookIT {

    static final String SECRET = "whsec_plJ3nmyCDGBKInavdOK15jsl";
    private static final String PROVIDER_ID = "email_123";

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    EmailLogRepository emailLogRepository;

    @Autowired
    WebhookReceiptRepository webhookReceiptRepository;

    private UUID emailLogId;

    @BeforeEach
    void seed() {
        emailLogRepository.deleteAll();
        webhookReceiptRepository.deleteAll();
        EmailLog emailLog = new EmailLog("ana@example.com", "TEST", "test:" + UUID.randomUUID());
        emailLog.markSent(PROVIDER_ID);
        emailLogId = emailLogRepository.save(emailLog).getId();
    }

    @AfterEach
    void tearDown() {
        emailLogRepository.deleteAll();
        webhookReceiptRepository.deleteAll();
    }

    @Test
    void bounceUpdatesStatusAndError() {
        String body = event("email.bounced", PROVIDER_ID, "\"bounce\":{\"message\":\"Mailbox does not exist\"}");

        assertThat(post(UUID.randomUUID().toString(), body)).hasStatusOk();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            EmailLog emailLog = emailLogRepository.findById(emailLogId).orElseThrow();
            assertThat(emailLog.getStatus()).isEqualTo(EmailStatus.BOUNCED);
            assertThat(emailLog.getErrorMessage()).isEqualTo("Mailbox does not exist");
        });
    }

    @Test
    void failedStoresReason() {
        String body = event("email.failed", PROVIDER_ID, "\"failed\":{\"reason\":\"Quota exceeded\"}");

        assertThat(post(UUID.randomUUID().toString(), body)).hasStatusOk();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            EmailLog emailLog = emailLogRepository.findById(emailLogId).orElseThrow();
            assertThat(emailLog.getStatus()).isEqualTo(EmailStatus.FAILED);
            assertThat(emailLog.getErrorMessage()).isEqualTo("Quota exceeded");
        });
    }

    @Test
    void sameDeliveryIsProcessedOnce() {
        String messageId = UUID.randomUUID().toString();

        assertThat(post(messageId, event("email.delivered", PROVIDER_ID, null))).hasStatusOk();
        assertThat(post(messageId, event("email.bounced", PROVIDER_ID, null))).hasStatusOk();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(statusOf(emailLogId)).isEqualTo(EmailStatus.DELIVERED));
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(statusOf(emailLogId)).isEqualTo(EmailStatus.DELIVERED));
        assertThat(webhookReceiptRepository.count()).isEqualTo(1);
    }

    @Test
    void invalidSignatureIsRejected() {
        String body = event("email.delivered", PROVIDER_ID, null);
        String timestamp = String.valueOf(Instant.now().getEpochSecond());

        var result = mockMvc.post().uri("/api/webhooks/resend")
                .contentType(MediaType.APPLICATION_JSON)
                .header("svix-id", "msg_1")
                .header("svix-timestamp", timestamp)
                .header("svix-signature", "v1,AAAA")
                .content(body)
                .exchange();

        assertThat(result).hasStatus(401);
        assertThat(statusOf(emailLogId)).isEqualTo(EmailStatus.SENT);
        assertThat(webhookReceiptRepository.count()).isZero();
    }

    @Test
    void missingHeadersAreRejected() {
        var result = mockMvc.post().uri("/api/webhooks/resend")
                .contentType(MediaType.APPLICATION_JSON)
                .content(event("email.delivered", PROVIDER_ID, null))
                .exchange();

        assertThat(result).hasStatus(401);
        assertThat(webhookReceiptRepository.count()).isZero();
    }

    @Test
    void signedButMalformedPayloadIsRejectedWithoutReceipt() {
        assertThat(post(UUID.randomUUID().toString(), "not json")).hasStatus(400);
        assertThat(webhookReceiptRepository.count()).isZero();
    }

    @Test
    void deliveredDoesNotGoBackToSent() {
        assertThat(post(UUID.randomUUID().toString(), event("email.delivered", PROVIDER_ID, null))).hasStatusOk();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(statusOf(emailLogId)).isEqualTo(EmailStatus.DELIVERED));

        assertThat(post(UUID.randomUUID().toString(), event("email.sent", PROVIDER_ID, null))).hasStatusOk();

        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(statusOf(emailLogId)).isEqualTo(EmailStatus.DELIVERED));
    }

    @Test
    void unknownEmailIdIsIgnored() {
        assertThat(post(UUID.randomUUID().toString(), event("email.delivered", "email_unknown", null)))
                .hasStatusOk();
        assertThat(statusOf(emailLogId)).isEqualTo(EmailStatus.SENT);
    }

    @Test
    void eventWithoutEmailIdDoesNotTouchSmtpRecords() {
        EmailLog smtpEmailLog = new EmailLog("bob@example.com", "TEST", "test:" + UUID.randomUUID());
        smtpEmailLog.markSent(null);
        UUID smtpEmailLogId = emailLogRepository.save(smtpEmailLog).getId();
        String body = "{\"type\":\"email.bounced\",\"data\":{\"bounce\":{\"message\":\"No id\"}}}";

        assertThat(post(UUID.randomUUID().toString(), body)).hasStatusOk();

        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).untilAsserted(() -> {
            EmailLog unchangedSmtp = emailLogRepository.findById(smtpEmailLogId).orElseThrow();
            assertThat(unchangedSmtp.getStatus()).isEqualTo(EmailStatus.SENT);
            assertThat(unchangedSmtp.getErrorMessage()).isNull();
            EmailLog unchangedResend = emailLogRepository.findById(emailLogId).orElseThrow();
            assertThat(unchangedResend.getStatus()).isEqualTo(EmailStatus.SENT);
            assertThat(unchangedResend.getErrorMessage()).isNull();
        });
    }

    @Test
    void signatureIsCheckedOverRawBody() {
        String body = "{\n  \"type\": \"email.bounced\",\n  \"data\": {\n    \"email_id\": \"" + PROVIDER_ID
                + "\",\n    \"bounce\": { \"message\": \"Caixa de ação cheia\" }\n  }\n}\n";

        assertThat(post(UUID.randomUUID().toString(), body)).hasStatusOk();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            EmailLog emailLog = emailLogRepository.findById(emailLogId).orElseThrow();
            assertThat(emailLog.getStatus()).isEqualTo(EmailStatus.BOUNCED);
            assertThat(emailLog.getErrorMessage()).isEqualTo("Caixa de ação cheia");
        });
    }

    private EmailStatus statusOf(UUID id) {
        return emailLogRepository.findById(id).orElseThrow().getStatus();
    }

    private org.springframework.test.web.servlet.assertj.MvcTestResult post(String messageId, String body) {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        return mockMvc.post().uri("/api/webhooks/resend")
                .contentType(MediaType.APPLICATION_JSON)
                .header("svix-id", messageId)
                .header("svix-timestamp", timestamp)
                .header("svix-signature", "v1," + sign(SECRET, messageId, timestamp, body))
                .content(body.getBytes(StandardCharsets.UTF_8))
                .exchange();
    }

    private static String event(String type, String emailId, String extraDataFields) {
        return "{\"type\":\"" + type + "\",\"data\":{\"email_id\":\"" + emailId + "\""
                + (extraDataFields == null ? "" : "," + extraDataFields) + "}}";
    }

    static String sign(String secret, String messageId, String timestamp, String body) {
        try {
            byte[] key = Base64.getDecoder().decode(secret.substring("whsec_".length()));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            byte[] signature = mac.doFinal(
                    (messageId + "." + timestamp + "." + body).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
