package org.opencommerce.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.time.Instant;
import java.util.UUID;

public record EmailLogView(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
        @Schema(requiredMode = RequiredMode.REQUIRED) Instant updatedAt,
        @Schema(requiredMode = RequiredMode.REQUIRED) String recipient,
        String subject,
        @Schema(requiredMode = RequiredMode.REQUIRED) String template,
        @Schema(requiredMode = RequiredMode.REQUIRED) EmailStatus status,
        String errorMessage) {
}
