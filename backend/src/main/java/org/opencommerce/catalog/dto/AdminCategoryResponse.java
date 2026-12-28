package org.opencommerce.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.util.UUID;

public record AdminCategoryResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(types = {"string", "null"}, format = "uuid") UUID parentId,
        @Schema(requiredMode = RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = RequiredMode.REQUIRED) String slug,
        @Schema(requiredMode = RequiredMode.REQUIRED) int displayOrder,
        @Schema(types = {"string", "null"}) String seoTitle,
        @Schema(types = {"string", "null"}) String seoDescription,
        @Schema(requiredMode = RequiredMode.REQUIRED) boolean active,
        @Schema(requiredMode = RequiredMode.REQUIRED) long version) {
}
