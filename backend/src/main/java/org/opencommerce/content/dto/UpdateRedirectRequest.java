package org.opencommerce.content.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.opencommerce.content.helper.RedirectPathHelper;

public record UpdateRedirectRequest(
        @NotBlank @Size(max = RedirectPathHelper.MAX_PATH_LENGTH) String sourcePath,
        @NotBlank @Size(max = RedirectPathHelper.MAX_PATH_LENGTH) String targetPath,
        @NotNull Boolean active) {
}
