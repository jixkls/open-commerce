package org.opencommerce.identity.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import org.opencommerce.identity.AdminAuthStatus;

public record AdminSessionResponse(
        @Schema(requiredMode = RequiredMode.REQUIRED) AdminAuthStatus status,
        @JsonInclude(JsonInclude.Include.NON_NULL) AdminUserResponse user,
        @JsonInclude(JsonInclude.Include.NON_NULL) String pendingEmail) {
}
