package org.opencommerce.notification.integration.resend;

import java.util.List;
import java.util.Map;
import org.opencommerce.notification.config.EmailProperties;
import org.opencommerce.notification.error.EmailDeliveryException;
import org.opencommerce.notification.integration.EmailSender;
import org.opencommerce.notification.integration.OutgoingEmail;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

class ResendEmailSender implements EmailSender {

    private static final String CONCURRENT_IDEMPOTENT_REQUESTS = "concurrent_idempotent_requests";

    private final RestClient restClient;
    private final String apiKey;

    ResendEmailSender(RestClient.Builder restClientBuilder, EmailProperties.Resend resendProperties) {
        this.restClient = restClientBuilder.baseUrl(resendProperties.baseUrl()).build();
        this.apiKey = resendProperties.apiKey();
    }

    @Override
    public String send(OutgoingEmail email) {
        Map<String, Object> requestBody = Map.of(
                "from", email.from(),
                "to", List.of(email.to()),
                "subject", email.subject(),
                "html", email.html());
        try {
            ResendResponse response = restClient.post()
                    .uri("/emails")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .header("Idempotency-Key", email.idempotencyKey())
                    .body(requestBody)
                    .retrieve()
                    .body(ResendResponse.class);
            return response == null ? null : response.id();
        } catch (HttpStatusCodeException exception) {
            String responseBody = exception.getResponseBodyAsString();
            throw new EmailDeliveryException(
                    "Resend responded " + exception.getStatusCode().value() + ": " + responseBody,
                    isRetryable(exception.getStatusCode(), responseBody), exception);
        } catch (ResourceAccessException exception) {
            throw new EmailDeliveryException("Resend delivery failed: " + exception.getMessage(), true, exception);
        }
    }

    private static boolean isRetryable(HttpStatusCode statusCode, String responseBody) {
        int status = statusCode.value();
        return status == 429
                || statusCode.is5xxServerError()
                || (status == 409 && responseBody.contains(CONCURRENT_IDEMPOTENT_REQUESTS));
    }

    private record ResendResponse(String id) {
    }
}
