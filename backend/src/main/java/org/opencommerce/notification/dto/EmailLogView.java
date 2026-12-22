package org.opencommerce.notification.dto;

import java.time.Instant;
import java.util.UUID;

public record EmailLogView(
        UUID id,
        Instant createdAt,
        Instant updatedAt,
        String recipient,
        String subject,
        String template,
        EmailStatus status,
        String errorMessage) {
}
