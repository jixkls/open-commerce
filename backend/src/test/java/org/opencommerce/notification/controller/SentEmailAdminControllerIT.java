package org.opencommerce.notification.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.AdminUserFixtures;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK, properties = "opencommerce.email.provider=smtp")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SentEmailAdminControllerIT {

    private static final String ADMIN_EMAIL = "emails-admin@example.com";
    private static final String CSRF_COOKIE = "XSRF-TOKEN";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    EmailLogRepository emailLogRepository;

    @Autowired
    GenericContainer<?> mailpitContainer;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    AdminUserRepository adminUserRepository;

    @Autowired
    JdbcClient jdbc;

    @MockitoSpyBean
    EmailSender emailSender;

    AdminUser admin;

    @BeforeEach
    void clean() {
        emailLogRepository.deleteAll();
        admin = AdminUserFixtures.ensure(adminUserRepository,
                new AdminUser("Emails Admin", ADMIN_EMAIL, "hash", AdminRole.ADMIN));
    }

    @AfterEach
    void tearDown() {
        Mockito.reset(emailSender);
        emailLogRepository.deleteAll();
        AdminUserFixtures.deleteWithoutAuditTrail(jdbc);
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
        long auditEntriesBefore = auditEntryCount();

        assertThat(exchangeTest("{\"recipient\":\"not-an-email\"}")).hasStatus(400);
        assertThat(exchangeTest("{\"recipient\":\"\"}")).hasStatus(400);
        assertThat(emailLogRepository.count()).isZero();
        assertThat(auditEntryCount()).isEqualTo(auditEntriesBefore);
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
        assertThat(exchangeResend(UUID.randomUUID().toString())).hasStatus(404);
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

    @Test
    void listWithoutSessionReturns401() {
        assertThat(mockMvc.get().uri("/api/admin/emails")).hasStatus(401);
    }

    @Test
    void operatorWithoutEmailsModuleGets403() {
        RequestPostProcessor operator = user("emails-operator@example.com").authorities(
                new SimpleGrantedAuthority(AdminRole.OPERATOR.authority()));
        String csrfToken = csrfToken();

        assertThat(mockMvc.get().uri("/api/admin/emails").with(operator)).hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/emails/" + UUID.randomUUID() + "/resend")
                .with(operator)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken))
                .hasStatus(403);
    }

    @Test
    void managerWithEmailsModuleCannotSendTestEmail() {
        assertThat(exchangeTestAs(withEmailsModule("emails-manager@example.com", AdminRole.MANAGER))).hasStatus(403);
        assertThat(emailLogRepository.count()).isZero();
    }

    @Test
    void operatorWithEmailsModuleCannotSendTestEmailButCanList() {
        RequestPostProcessor operator = withEmailsModule("emails-operator@example.com", AdminRole.OPERATOR);

        assertThat(exchangeTestAs(operator)).hasStatus(403);
        assertThat(mockMvc.get().uri("/api/admin/emails").with(operator)).hasStatus(200);
        assertThat(emailLogRepository.count()).isZero();
    }

    @Test
    void resendWritesAuditEntry() throws Exception {
        String recipient = uniqueRecipient();
        String originalId = postTest(recipient).path("id").asString();

        String resentId = postResend(originalId).path("id").asString();

        Map<String, Object> row = auditEntry(resentId);
        assertThat(row)
                .containsEntry("admin_user_id", admin.getId())
                .containsEntry("action", "RESEND_EMAIL")
                .containsEntry("entity_type", "EmailLog")
                .containsEntry("before_state", null);
        assertThat(jsonMapper.readTree((String) row.get("after_state"))).isEqualTo(jsonMapper.valueToTree(
                Map.of("template", "TEST", "recipient", recipient, "status", "SENT", "resendOf", originalId)));
    }

    @Test
    void testEmailWritesAuditEntry() throws Exception {
        String recipient = uniqueRecipient();

        String createdId = postTest(recipient).path("id").asString();

        Map<String, Object> row = auditEntry(createdId);
        assertThat(row)
                .containsEntry("admin_user_id", admin.getId())
                .containsEntry("action", "SEND_TEST_EMAIL")
                .containsEntry("entity_type", "EmailLog")
                .containsEntry("before_state", null);
        assertThat(jsonMapper.readTree((String) row.get("after_state"))).isEqualTo(jsonMapper.valueToTree(
                Map.of("template", "TEST", "recipient", recipient, "status", "SENT")));
    }

    @Test
    void retryableFailureIsAuditedAsFailedWithoutErrorMessage() throws Exception {
        String recipient = uniqueRecipient();
        doThrow(new EmailDeliveryException("provider unavailable", true, null))
                .when(emailSender).send(any(OutgoingEmail.class));

        JsonNode created = postTest(recipient);

        assertThat(created.path("status").asString()).isEqualTo("FAILED");
        Map<String, Object> row = auditEntry(created.path("id").asString());
        assertThat(jsonMapper.readTree((String) row.get("after_state"))).isEqualTo(jsonMapper.valueToTree(
                Map.of("template", "TEST", "recipient", recipient, "status", "FAILED")));
    }

    @Test
    void unknownResendIdWritesNoAuditEntry() {
        long auditEntriesBefore = auditEntryCount();

        assertThat(exchangeResend(UUID.randomUUID().toString())).hasStatus(404);

        assertThat(auditEntryCount()).isEqualTo(auditEntriesBefore);
    }

    private RequestPostProcessor emailsAdmin() {
        return withEmailsModule(ADMIN_EMAIL, AdminRole.ADMIN);
    }

    private RequestPostProcessor withEmailsModule(String email, AdminRole role) {
        return user(email).authorities(
                new SimpleGrantedAuthority(role.authority()),
                new SimpleGrantedAuthority(AdminModule.EMAILS.authority()));
    }

    private String csrfToken() {
        return mockMvc.get().uri("/api/admin/auth/session").exchange().getResponse().getCookie(CSRF_COOKIE).getValue();
    }

    private MvcTestResult exchangeTest(String body) {
        return exchangeTest(emailsAdmin(), body);
    }

    private MvcTestResult exchangeTestAs(RequestPostProcessor requester) {
        return exchangeTest(requester, "{\"recipient\":\"ana@example.com\"}");
    }

    private MvcTestResult exchangeTest(RequestPostProcessor requester, String body) {
        String csrfToken = csrfToken();
        return mockMvc.post().uri("/api/admin/emails/test")
                .with(requester)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private MvcTestResult exchangeResend(String emailLogId) {
        String csrfToken = csrfToken();
        return mockMvc.post().uri("/api/admin/emails/" + emailLogId + "/resend")
                .with(emailsAdmin())
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .exchange();
    }

    private Map<String, Object> auditEntry(String entityId) {
        return jdbc.sql("""
                        SELECT admin_user_id, action, entity_type, before_state::text AS before_state,
                               after_state::text AS after_state
                        FROM audit_log WHERE entity_id = :id
                        """)
                .param("id", UUID.fromString(entityId))
                .query()
                .singleRow();
    }

    private long auditEntryCount() {
        return jdbc.sql("SELECT count(*) FROM audit_log").query(Long.class).single();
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
        MvcTestResult result = exchangeTest(jsonMapper.writeValueAsString(Map.of("recipient", recipient)));
        assertThat(result).hasStatus(201);
        return jsonMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode postResend(String emailLogId) throws Exception {
        MvcTestResult result = exchangeResend(emailLogId);
        assertThat(result).hasStatus(201);
        return jsonMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode get(String uri) throws Exception {
        var result = mockMvc.get().uri(uri).with(emailsAdmin()).exchange();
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
