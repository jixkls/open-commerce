package org.opencommerce.notification.service;

import java.time.Instant;
import org.opencommerce.notification.config.EmailProperties;
import org.opencommerce.notification.error.InvalidWebhookSignatureException;
import org.opencommerce.notification.error.MalformedWebhookException;
import org.opencommerce.notification.event.ResendDeliveryReported;
import org.opencommerce.notification.helper.SvixSignatureVerifier;
import org.opencommerce.shared.webhook.WebhookProvider;
import org.opencommerce.shared.webhook.WebhookReceiptService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ResendWebhookService {

    private final EmailProperties emailProperties;
    private final JsonMapper jsonMapper;
    private final WebhookReceiptService webhookReceiptService;
    private final ApplicationEventPublisher eventPublisher;

    public ResendWebhookService(EmailProperties emailProperties, JsonMapper jsonMapper,
            WebhookReceiptService webhookReceiptService, ApplicationEventPublisher eventPublisher) {
        this.emailProperties = emailProperties;
        this.jsonMapper = jsonMapper;
        this.webhookReceiptService = webhookReceiptService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public void receive(String messageId, String timestampSeconds, String signatureHeader, String rawBody) {
        if (!SvixSignatureVerifier.isValid(emailProperties.resend().webhookSecret(), messageId, timestampSeconds,
                signatureHeader, rawBody, Instant.now())) {
            throw new InvalidWebhookSignatureException();
        }
        ResendDeliveryReported event = parse(rawBody);
        if (webhookReceiptService.registerFirstTime(WebhookProvider.RESEND, messageId)) {
            eventPublisher.publishEvent(event);
        }
    }

    private ResendDeliveryReported parse(String rawBody) {
        try {
            JsonNode payload = jsonMapper.readTree(rawBody);
            String type = payload.path("type").asString(null);
            if (type == null) {
                throw new IllegalArgumentException("Missing event type");
            }
            JsonNode data = payload.path("data");
            String detail = data.path("bounce").path("message").asString(null);
            if (detail == null) {
                detail = data.path("failed").path("reason").asString(null);
            }
            return new ResendDeliveryReported(data.path("email_id").asString(null), type, detail);
        } catch (RuntimeException exception) {
            throw new MalformedWebhookException(exception);
        }
    }
}
