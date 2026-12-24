package org.opencommerce.identity.dto;

import java.time.Instant;
import java.util.UUID;

public record AuditLogSearch(
        String author,
        String entityType,
        UUID entityId,
        String action,
        Instant from,
        Instant to) {
}
