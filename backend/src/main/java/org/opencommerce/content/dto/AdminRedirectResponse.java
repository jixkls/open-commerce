package org.opencommerce.content.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminRedirectResponse(
        UUID id,
        String sourcePath,
        String targetPath,
        long hitCount,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {
}
