package org.opencommerce.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.opencommerce.shared.persistence.FieldChange;

public record AuditLogEntryResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) Instant occurredAt,
        @Schema(requiredMode = RequiredMode.REQUIRED) String action,
        @Schema(requiredMode = RequiredMode.REQUIRED) String entityType,
        @Schema(types = {"string", "null"}, format = "uuid") UUID entityId,
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID authorId,
        @Schema(requiredMode = RequiredMode.REQUIRED) String authorName,
        @Schema(requiredMode = RequiredMode.REQUIRED) String authorEmail,
        @Schema(requiredMode = RequiredMode.REQUIRED) List<FieldChange> changes) {
}
