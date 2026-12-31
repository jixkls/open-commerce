package org.opencommerce.storage.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

/**
 * Public unsigned delivery URLs for each generated image variant.
 */
public record ImageUrls(
        @Schema(requiredMode = RequiredMode.REQUIRED) String thumb,
        @Schema(requiredMode = RequiredMode.REQUIRED) String card,
        @Schema(requiredMode = RequiredMode.REQUIRED) String zoom) {
}
