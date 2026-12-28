package org.opencommerce.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

public record TwoFactorSetupResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) String secret,
        @Schema(requiredMode = RequiredMode.REQUIRED) String otpauthUri,
        @Schema(requiredMode = RequiredMode.REQUIRED) String issuer,
        @Schema(requiredMode = RequiredMode.REQUIRED) String accountEmail) {
}
