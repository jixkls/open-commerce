package org.opencommerce.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.util.UUID;
import org.opencommerce.storage.dto.ImageUrls;

public record StoreProductImageResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) ImageUrls urls,
        @Schema(requiredMode = RequiredMode.REQUIRED) int displayOrder,
        @Schema(types = {"string", "null"}) String altText) {
}
