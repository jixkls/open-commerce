package org.opencommerce.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public record UpdateProductRequest(
        @NotNull UUID mainCategoryId,
        List<@NotNull UUID> extraCategoryIds,
        @NotBlank @Size(max = 255) String name,
        @NotBlank @Size(max = 255) @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*") String slug,
        @Size(max = 50000) String descriptionHtml,
        @Size(max = 255) String seoTitle,
        @Size(max = 500) String seoDescription,
        @Pattern(regexp = "[0-9]{8}") String ncm,
        @Pattern(regexp = "[0-8]") String originCode,
        @Pattern(regexp = "[123567][0-9]{3}") String defaultCfop,
        @Pattern(regexp = "([0-9]{2}|[0-9]{3})") String cstCsosn,
        @Pattern(regexp = "[0-9]{6}") String cClassTrib,
        @NotNull @PositiveOrZero Long version) {

    public UpdateProductRequest {
        extraCategoryIds = extraCategoryIds == null
                ? List.of()
                : Collections.unmodifiableList(new ArrayList<>(extraCategoryIds));
        descriptionHtml = blankToNull(descriptionHtml);
        seoTitle = blankToNull(seoTitle);
        seoDescription = blankToNull(seoDescription);
        ncm = blankToNull(ncm);
        originCode = blankToNull(originCode);
        defaultCfop = blankToNull(defaultCfop);
        cstCsosn = blankToNull(cstCsosn);
        cClassTrib = blankToNull(cClassTrib);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
