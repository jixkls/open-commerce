package org.opencommerce.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.util.List;
import java.util.UUID;

public record StoreCategoryDetailResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = RequiredMode.REQUIRED) String slug,
        @Schema(types = {"string", "null"}) String seoTitle,
        @Schema(types = {"string", "null"}) String seoDescription,
        @Schema(requiredMode = RequiredMode.REQUIRED) List<StoreCategoryBreadcrumbResponse> breadcrumbs,
        @Schema(requiredMode = RequiredMode.REQUIRED) List<StoreCategoryNodeResponse> children) {
}
