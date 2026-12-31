package org.opencommerce.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.math.BigDecimal;
import java.util.UUID;

public record StoreProductSummaryResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = RequiredMode.REQUIRED) String slug,
        @Schema(requiredMode = RequiredMode.REQUIRED) StoreCategoryBreadcrumbResponse mainCategory,
        StoreProductImageResponse primaryImage,
        @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal minPrice,
        @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal maxPrice,
        @Schema(types = {"number", "null"}) BigDecimal compareAtPrice,
        @Schema(requiredMode = RequiredMode.REQUIRED) boolean inStock) {
}
