package org.opencommerce.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.util.UUID;
import org.opencommerce.storage.dto.ImageUrls;

public record AdminProductImageResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) String storageKey,
        @Schema(requiredMode = RequiredMode.REQUIRED) ImageUrls urls,
        @Schema(requiredMode = RequiredMode.REQUIRED) int displayOrder,
        String altText,
        @Schema(requiredMode = RequiredMode.REQUIRED) long version) {
}
