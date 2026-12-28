package org.opencommerce.content.dto;

import java.util.UUID;

public record StoreRedirectResponse(
        UUID id,
        String sourcePath,
        String targetPath) {
}
