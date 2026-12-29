package org.opencommerce.catalog.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Map;

public record UpdateProductVariantRequest(
        @NotBlank @Size(max = 100) String sku,
        @Pattern(regexp = "([0-9]{8}|[0-9]{12}|[0-9]{13}|[0-9]{14})") String gtin,
        Map<String, String> optionValues,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal price,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal compareAtPrice,
        @Positive Integer weightGrams,
        @Positive Integer heightCm,
        @Positive Integer widthCm,
        @Positive Integer lengthCm,
        @NotNull Boolean active,
        @NotNull @PositiveOrZero Long version) {

    public UpdateProductVariantRequest {
        gtin = gtin == null || gtin.isBlank() ? null : gtin.strip();
        optionValues = optionValues == null ? Map.of() : optionValues;
    }
}
