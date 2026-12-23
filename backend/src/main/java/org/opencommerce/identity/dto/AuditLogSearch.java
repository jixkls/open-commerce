package org.opencommerce.identity.dto;

import java.time.Instant;
import java.util.UUID;

/** Optional filters of the audit log; {@code from} is inclusive and {@code to} is exclusive. */
public record AuditLogSearch(
        String author,
        String entityType,
        UUID entityId,
        String action,
        Instant from,
        Instant to) {
}
