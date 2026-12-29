package org.opencommerce.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;

public record AdminUserDetailResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = RequiredMode.REQUIRED) String email,
        @Schema(requiredMode = RequiredMode.REQUIRED) AdminRole role,
        @Schema(requiredMode = RequiredMode.REQUIRED) List<AdminModule> modules,
        @Schema(requiredMode = RequiredMode.REQUIRED) boolean active,
        @Schema(requiredMode = RequiredMode.REQUIRED) boolean twoFactorEnabled,
        @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt) {
}
