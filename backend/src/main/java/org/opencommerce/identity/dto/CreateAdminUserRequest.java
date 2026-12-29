package org.opencommerce.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.entity.AdminUser;

public record CreateAdminUserRequest(
        @NotBlank @Size(max = 100) @Schema(requiredMode = RequiredMode.REQUIRED) String name,
        @NotBlank @Email @Size(max = 100) @Schema(requiredMode = RequiredMode.REQUIRED) String email,
        @NotBlank @Size(min = 12, max = 200) @Schema(requiredMode = RequiredMode.REQUIRED) String password,
        @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) AdminRole role,
        Set<@NotNull AdminModule> modules) {

    public CreateAdminUserRequest {
        name = name == null ? null : name.strip();
        email = email == null ? null : AdminUser.normalizeEmail(email);
    }

    @Override
    public String toString() {
        return "CreateAdminUserRequest[name=" + name + ", email=" + email
                + ", role=" + role + ", modules=" + modules + ", password=***]";
    }
}
