package org.opencommerce.notification.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.entity.EmailLog;
import org.opencommerce.notification.error.EmailDeliveryException;
import org.opencommerce.notification.integration.EmailSender;
import org.opencommerce.notification.integration.OutgoingEmail;
import org.opencommerce.notification.repository.EmailLogRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK, properties = "opencommerce.email.provider=smtp")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SentEmailAdminControllerIT {

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    EmailLogRepository emailLogRepository;

    @Autowired
    GenericContainer<?> mailpitContainer;

    @Autowired
    JsonMapper jsonMapper;

    @MockitoSpyBean
    EmailSender emailSender;

    @BeforeEach
    void clean() {
        emailLogRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        Mockito.reset(emailSender);
        emailLogRepository.deleteAll();
    }

    @Test
    void sendsTestEmailAndListsIt() throws Exception {
        String recipient = uniqueRecipient();

        JsonNode created = postTest(recipient);

        assertThat(created.path("status").asString()).isEqualTo("SENT");
        assertThat(created.path("recipient").asString()).isEqualTo(recipient);
        JsonNode listed = get("/api/admin/emails?recipient=" + recipient);
        assertThat(listed.path("totalElements").asLong()).isEqualTo(1);
        assertThat(listed.path("items").get(0).path("id").asString()).isEqualTo(created.path("id").asString());
    }

    @Test
    void testEmailTrimsRecipient() throws Exception {
        JsonNode created = postTest("  Ana@Example.com ");

        assertThat(created.path("recipient").asString()).isEqualTo("Ana@Example.com");
    }

    @Test
    void testEmailWithInvalidRecipientReturns400() {
        assertThat(mockMvc.post().uri("/api/admin/emails/test").contentType(MediaType.APPLICATION_JSON)
                .content("{\"recipient\":\"not-an-email\"}")).hasStatus(400);
        assertThat(mockMvc.post().uri("/api/admin/emails/test").contentType(MediaType.APPLICATION_JSON)
                .content("{\"recipient\":\"\"}")).hasStatus(400);
        assertThat(emailLogRepository.count()).isZero();
    }

    @Test
    void resendCreatesNewRecordAndKeepsOriginal() throws Exception {
        String recipient = uniqueRecipient();
        JsonNode original = postTest(recipient);
        String originalId = original.path("id").asString();

        JsonNode resent = postResend(originalId);

        assertThat(resent.path("id").asString()).isNotEqualTo(originalId);
        assertThat(resent.path("status").asString()).isEqualTo("SENT");
        assertThat(emailLogRepository.count()).isEqualTo(2);
        EmailLog originalAfter = emailLogRepository.findById(UUID.fromString(originalId)).orElseThrow();
        assertThat(originalAfter.getStatus()).isEqualTo(EmailStatus.SENT);
        assertThat(originalAfter.getUpdatedAt()).isEqualTo(Instant.parse(original.path("updatedAt").asString()));
        EmailLog resentLog = emailLogRepository.findById(UUID.fromString(resent.path("id").asString())).orElseThrow();
        assertThat(resentLog.getIdempotencyKey()).endsWith(":resend:2");
        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(mailpitMessageCount(recipient)).isEqualTo(2));
    }

    @Test
    void resendOfResendUsesBaseKey() throws Exception {
        JsonNode original = postTest(uniqueRecipient());
        JsonNode firstResend = postResend(original.path("id").asString());

        JsonNode secondResend = postResend(firstResend.path("id").asString());

        EmailLog secondResendLog = emailLogRepository
                .findById(UUID.fromString(secondResend.path("id").asString())).orElseThrow();
        assertThat(secondResendLog.getIdempotencyKey()).endsWith(":resend:3");
        assertThat(secondResendLog.getIdempotencyKey()).doesNotContain(":resend:2");
    }

    @Test
    void resendUnknownIdReturns404() {
        assertThat(mockMvc.post().uri("/api/admin/emails/" + UUID.randomUUID() + "/resend")).hasStatus(404);
    }

    @Test
    void failedResendReturnsFailedRecordNot5xx() throws Exception {
        JsonNode original = postTest(uniqueRecipient());
        doThrow(new EmailDeliveryException("mailbox rejected", false, null))
                .when(emailSender).send(any(OutgoingEmail.class));

        JsonNode resent = postResend(original.path("id").asString());

        assertThat(resent.path("status").asString()).isEqualTo("FAILED");
        assertThat(resent.path("errorMessage").asString()).isNotBlank();
    }

    @Test
    void listFiltersByStatusAndRecipient() throws Exception {
        emailLogRepository.save(sentLog("ana@example.com"));
        EmailLog failedLog = new EmailLog("bruno@example.com", "TEST", "test:" + UUID.randomUUID());
        failedLog.markFailed("boom");
        emailLogRepository.save(failedLog);

        assertThat(get("/api/admin/emails?recipient=ANA@").path("items")).hasSize(1);
        assertThat(get("/api/admin/emails?recipient=ANA@").path("items").get(0).path("recipient").asString())
                .isEqualTo("ana@example.com");
        JsonNode failedOnly = get("/api/admin/emails?status=FAILED");
        assertThat(failedOnly.path("items")).hasSize(1);
        assertThat(failedOnly.path("items").get(0).path("recipient").asString()).isEqualTo("bruno@example.com");
        assertThat(get("/api/admin/emails?status=FAILED&recipient=ana").path("items")).isEmpty();
        assertThat(get("/api/admin/emails").path("totalElements").asLong()).isEqualTo(2);
    }

    @Test
    void listIsNewestFirst() throws Exception {
        emailLogRepository.save(sentLog("first@example.com"));
        Thread.sleep(5);
        emailLogRepository.save(sentLog("second@example.com"));

        JsonNode items = get("/api/admin/emails").path("items");

        assertThat(items.get(0).path("recipient").asString()).isEqualTo("second@example.com");
        assertThat(items.get(1).path("recipient").asString()).isEqualTo("first@example.com");
    }

    @Test
    void listClampsSizeAndHandlesPageBeyondEnd() throws Exception {
        emailLogRepository.save(sentLog("ana@example.com"));

        JsonNode clamped = get("/api/admin/emails?size=500");
        JsonNode beyondEnd = get("/api/admin/emails?page=99");

        assertThat(clamped.path("size").asInt()).isEqualTo(100);
        assertThat(beyondEnd.path("items")).isEmpty();
        assertThat(beyondEnd.path("totalElements").asLong()).isEqualTo(1);
    }

    private EmailLog sentLog(String recipient) {
        EmailLog emailLog = new EmailLog(recipient, "TEST", "test:" + UUID.randomUUID());
        emailLog.markSent(null);
        return emailLog;
    }

    private String uniqueRecipient() {
        return "admin-" + UUID.randomUUID() + "@example.com";
    }

    private JsonNode postTest(String recipient) throws Exception {
        var result = mockMvc.post().uri("/api/admin/emails/test").contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(java.util.Map.of("recipient", recipient))).exchange();
        assertThat(result).hasStatus(201);
        return jsonMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode postResend(String emailLogId) throws Exception {
        var result = mockMvc.post().uri("/api/admin/emails/" + emailLogId + "/resend").exchange();
        assertThat(result).hasStatus(201);
        return jsonMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode get(String uri) throws Exception {
        var result = mockMvc.get().uri(uri).exchange();
        assertThat(result).hasStatusOk();
        return jsonMapper.readTree(result.getResponse().getContentAsString());
    }

    private int mailpitMessageCount(String recipient) throws Exception {
        String query = URLEncoder.encode("to:\"" + recipient + "\"", StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://" + mailpitContainer.getHost() + ":"
                + mailpitContainer.getMappedPort(8025) + "/api/v1/search?query=" + query)).build();
        String body = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body();
        List<JsonNode> messages = jsonMapper.readTree(body).path("messages").valueStream().toList();
        return messages.size();
    }
}
