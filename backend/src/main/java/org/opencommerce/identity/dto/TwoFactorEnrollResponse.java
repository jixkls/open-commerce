package org.opencommerce.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.util.List;

public record TwoFactorEnrollResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) AdminUserResponse user,
        @Schema(requiredMode = RequiredMode.REQUIRED) List<String> recoveryCodes) {
}
