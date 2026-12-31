package org.opencommerce.catalog.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record UpdateProductImageRequest(
        @Size(max = 255) String altText,
        @NotNull @PositiveOrZero Long version) {
}
