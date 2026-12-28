package org.opencommerce.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;

public record UpdateAdminUserRequest(
        @NotBlank @Size(max = 100) @Schema(requiredMode = RequiredMode.REQUIRED) String name,
        @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) AdminRole role,
        Set<@NotNull AdminModule> modules) {

    public UpdateAdminUserRequest {
        name = name == null ? null : name.strip();
    }
}
