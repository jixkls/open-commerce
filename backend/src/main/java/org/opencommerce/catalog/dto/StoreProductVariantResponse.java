package org.opencommerce.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

public record StoreProductVariantResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) String sku,
        @Schema(types = {"string", "null"}) String gtin,
        @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, String> optionValues,
        @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal price,
        @Schema(types = {"number", "null"}) BigDecimal compareAtPrice,
        @Schema(requiredMode = RequiredMode.REQUIRED) boolean inStock) {
}
