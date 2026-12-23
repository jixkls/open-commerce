package org.opencommerce.notification.integration.resend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.notification.config.EmailProperties;
import org.opencommerce.notification.error.EmailDeliveryException;
import org.opencommerce.notification.integration.OutgoingEmail;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ResendEmailSenderTest {

    private final OutgoingEmail outgoingEmail = new OutgoingEmail(
            "Store <no-reply@example.com>", "customer@example.com", "Subject", "<p>Hi</p>", "order:1:PAID");

    private MockRestServiceServer mockRestServiceServer;
    private ResendEmailSender resendEmailSender;

    @BeforeEach
    void setUp() {
        RestClient.Builder restClientBuilder = RestClient.builder();
        mockRestServiceServer = MockRestServiceServer.bindTo(restClientBuilder).build();
        resendEmailSender = new ResendEmailSender(restClientBuilder,
                new EmailProperties.Resend("https://api.resend.com", "re_test", "whsec_test"));
    }

    @Test
    void sendsAuthorizationIdempotencyKeyAndBody() {
        mockRestServiceServer.expect(requestTo("https://api.resend.com/emails"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer re_test"))
                .andExpect(header("Idempotency-Key", "order:1:PAID"))
                .andExpect(jsonPath("$.from").value("Store <no-reply@example.com>"))
                .andExpect(jsonPath("$.to[0]").value("customer@example.com"))
                .andExpect(jsonPath("$.subject").value("Subject"))
                .andExpect(jsonPath("$.html").value("<p>Hi</p>"))
                .andRespond(withSuccess("{\"id\":\"email_123\"}", MediaType.APPLICATION_JSON));

        assertThat(resendEmailSender.send(outgoingEmail)).isEqualTo("email_123");
        mockRestServiceServer.verify();
    }

    @Test
    void rateLimitIsRetryable() {
        assertThat(failureFor(HttpStatus.TOO_MANY_REQUESTS, "{\"name\":\"rate_limit_exceeded\"}").isRetryable())
                .isTrue();
    }

    @Test
    void serverErrorIsRetryable() {
        EmailDeliveryException exception = failureFor(HttpStatus.SERVICE_UNAVAILABLE, "unavailable");
        assertThat(exception.isRetryable()).isTrue();
        assertThat(exception.getMessage()).isEqualTo("Resend responded 503: unavailable");
    }

    @Test
    void validationErrorIsPermanent() {
        assertThat(failureFor(HttpStatus.UNPROCESSABLE_ENTITY, "{\"name\":\"validation_error\"}").isRetryable())
                .isFalse();
    }

    @Test
    void changedPayloadForSameKeyIsPermanent() {
        assertThat(failureFor(HttpStatus.CONFLICT, "{\"name\":\"invalid_idempotent_request\"}").isRetryable())
                .isFalse();
    }

    @Test
    void concurrentIdempotentRequestIsRetryable() {
        assertThat(failureFor(HttpStatus.CONFLICT, "{\"name\":\"concurrent_idempotent_requests\"}").isRetryable())
                .isTrue();
    }

    private EmailDeliveryException failureFor(HttpStatus status, String responseBody) {
        mockRestServiceServer.expect(requestTo("https://api.resend.com/emails"))
                .andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON).body(responseBody));
        return catchThrowableOfType(EmailDeliveryException.class, () -> resendEmailSender.send(outgoingEmail));
    }
}
