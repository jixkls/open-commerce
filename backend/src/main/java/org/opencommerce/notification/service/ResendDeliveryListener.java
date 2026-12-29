package org.opencommerce.notification.service;

import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.event.ResendDeliveryReported;
import org.opencommerce.notification.repository.EmailLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class ResendDeliveryListener {

    private static final Logger log = LoggerFactory.getLogger(ResendDeliveryListener.class);

    private final EmailLogRepository emailLogRepository;

    ResendDeliveryListener(EmailLogRepository emailLogRepository) {
        this.emailLogRepository = emailLogRepository;
    }

    @ApplicationModuleListener
    void on(ResendDeliveryReported event) {
        EmailStatus newStatus = statusFor(event.type());
        if (newStatus == null) {
            return;
        }
        if (event.providerEmailId() == null || event.providerEmailId().isBlank()) {
            log.info("Ignoring Resend event {} without an e-mail id", event.type());
            return;
        }
        emailLogRepository.findByProviderId(event.providerEmailId()).ifPresentOrElse(
                emailLog -> emailLog.applyProviderStatus(newStatus, event.detail()),
                () -> log.info("Ignoring Resend event {} for unknown e-mail id {}", event.type(),
                        event.providerEmailId()));
    }

    private static EmailStatus statusFor(String type) {
        return switch (type) {
            case "email.sent" -> EmailStatus.SENT;
            case "email.delivered" -> EmailStatus.DELIVERED;
            case "email.bounced" -> EmailStatus.BOUNCED;
            case "email.complained" -> EmailStatus.COMPLAINED;
            case "email.failed" -> EmailStatus.FAILED;
            default -> null;
        };
    }
}
