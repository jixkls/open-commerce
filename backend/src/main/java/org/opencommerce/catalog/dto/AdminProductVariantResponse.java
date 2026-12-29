package org.opencommerce.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

public record AdminProductVariantResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID productId,
        @Schema(requiredMode = RequiredMode.REQUIRED) String sku,
        String gtin,
        @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, String> optionValues,
        BigDecimal price,
        BigDecimal compareAtPrice,
        Integer weightGrams,
        Integer heightCm,
        Integer widthCm,
        Integer lengthCm,
        @Schema(requiredMode = RequiredMode.REQUIRED) boolean active,
        @Schema(requiredMode = RequiredMode.REQUIRED) long version) {
}
