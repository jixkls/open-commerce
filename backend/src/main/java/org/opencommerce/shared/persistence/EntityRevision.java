package org.opencommerce.shared.persistence;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.time.Instant;
import java.util.List;

/** One Envers revision of an entity: who changed it, when, how, and which fields changed. */
public record EntityRevision(
        @Schema(requiredMode = RequiredMode.REQUIRED) long revision,
        @Schema(requiredMode = RequiredMode.REQUIRED) Instant changedAt,
        @Schema(requiredMode = RequiredMode.REQUIRED) String changedBy,
        @Schema(requiredMode = RequiredMode.REQUIRED) RevisionKind kind,
        @Schema(requiredMode = RequiredMode.REQUIRED) List<FieldChange> changes) {
}
