package org.opencommerce.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.opencommerce.catalog.entity.ProductStatus;

public record AdminProductResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID mainCategoryId,
        @Schema(requiredMode = RequiredMode.REQUIRED) List<UUID> extraCategoryIds,
        @Schema(requiredMode = RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = RequiredMode.REQUIRED) String slug,
        String descriptionHtml,
        @Schema(requiredMode = RequiredMode.REQUIRED) ProductStatus status,
        String seoTitle,
        String seoDescription,
        String ncm,
        String originCode,
        String defaultCfop,
        String cstCsosn,
        String cClassTrib,
        @Schema(requiredMode = RequiredMode.REQUIRED) long version,
        @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
        @Schema(requiredMode = RequiredMode.REQUIRED) Instant updatedAt,
        @Schema(requiredMode = RequiredMode.REQUIRED) List<AdminProductVariantResponse> variants,
        @Schema(requiredMode = RequiredMode.REQUIRED) List<AdminProductImageResponse> images,
        @Schema(requiredMode = RequiredMode.REQUIRED) List<String> missingActivationRequirements) {
}
