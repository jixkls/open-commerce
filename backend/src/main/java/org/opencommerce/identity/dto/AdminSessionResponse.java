package org.opencommerce.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

public record AdminSessionResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED, anyOf = AdminUserResponse.class, nullable = true,
                implementation = Object.class) AdminUserResponse user) {
}
