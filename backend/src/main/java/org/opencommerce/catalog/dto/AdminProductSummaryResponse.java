package org.opencommerce.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.opencommerce.catalog.entity.ProductStatus;
import org.opencommerce.storage.dto.ImageUrls;

public record AdminProductSummaryResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = RequiredMode.REQUIRED) String slug,
        @Schema(requiredMode = RequiredMode.REQUIRED) ProductStatus status,
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID mainCategoryId,
        @Schema(requiredMode = RequiredMode.REQUIRED) String mainCategoryName,
        ImageUrls coverImageUrls,
        @Schema(requiredMode = RequiredMode.REQUIRED) int variantCount,
        @Schema(requiredMode = RequiredMode.REQUIRED) int activeVariantCount,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        @Schema(requiredMode = RequiredMode.REQUIRED) long version,
        @Schema(requiredMode = RequiredMode.REQUIRED) Instant updatedAt) {
}
