package org.opencommerce.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.util.List;

public record AdminUserPageResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) List<AdminUserDetailResponse> items,
        @Schema(requiredMode = RequiredMode.REQUIRED) int page,
        @Schema(requiredMode = RequiredMode.REQUIRED) int size,
        @Schema(requiredMode = RequiredMode.REQUIRED) long totalItems,
        @Schema(requiredMode = RequiredMode.REQUIRED) int totalPages) {
}
