package org.opencommerce.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record UpdateCategoryRequest(
        UUID parentId,
        @NotBlank @Size(max = 255) String name,
        @NotBlank @Size(max = 255) @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*") String slug,
        @NotNull @PositiveOrZero Integer displayOrder,
        @Size(max = 255) String seoTitle,
        @Size(max = 500) String seoDescription,
        @NotNull Boolean active,
        @NotNull @PositiveOrZero Long version) {
}
