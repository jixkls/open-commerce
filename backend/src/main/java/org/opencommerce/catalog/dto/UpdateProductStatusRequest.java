package org.opencommerce.catalog.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.opencommerce.catalog.entity.ProductStatus;

public record UpdateProductStatusRequest(
        @NotNull ProductStatus status,
        @NotNull @PositiveOrZero Long version) {
}
