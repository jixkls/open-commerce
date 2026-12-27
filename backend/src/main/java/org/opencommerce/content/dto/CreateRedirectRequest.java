package org.opencommerce.content.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.opencommerce.content.helper.RedirectPathHelper;

public record CreateRedirectRequest(
        @NotBlank @Size(max = RedirectPathHelper.MAX_PATH_LENGTH) String sourcePath,
        @NotBlank @Size(max = RedirectPathHelper.MAX_PATH_LENGTH) String targetPath,
        Boolean active) {
}
