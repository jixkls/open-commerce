package org.opencommerce.catalog.helper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.entity.ProductVariant;
import org.opencommerce.shared.error.BusinessException;

class ProductActivationHelperTest {

    @Test
    void reportsInactiveCategoryMissingVariantAndMissingImage() {
        Category inactive = category(false);

        List<String> missing = ProductActivationHelper.missingRequirements(inactive, List.of(), 0);

        assertThat(missing).containsExactly(
                ProductActivationHelper.INACTIVE_MAIN_CATEGORY,
                ProductActivationHelper.MISSING_ACTIVE_VARIANT,
                ProductActivationHelper.MISSING_IMAGE);
    }

    @Test
    void ignoresInactiveVariantsAndReportsEveryMissingFieldOnActiveVariants() {
        Category active = category(true);
        ProductVariant inactiveComplete = variant(new BigDecimal("99.90"), 300, 10, 20, 30, false);
        ProductVariant activeIncomplete = variant(null, null, 10, null, 30, true);

        assertThat(ProductActivationHelper.missingRequirements(active, List.of(inactiveComplete), 1))
                .containsExactly(ProductActivationHelper.MISSING_ACTIVE_VARIANT);

        assertThat(ProductActivationHelper.missingRequirements(active, List.of(activeIncomplete), 0))
                .containsExactly(
                        ProductActivationHelper.MISSING_VARIANT_PRICE,
                        ProductActivationHelper.MISSING_VARIANT_WEIGHT,
                        ProductActivationHelper.MISSING_VARIANT_DIMENSIONS,
                        ProductActivationHelper.MISSING_IMAGE);
    }

    @Test
    void passesWhenAllRequirementsAreMetAndThrowsStructuredExceptionWhenNot() {
        Category active = category(true);
        ProductVariant complete = variant(new BigDecimal("0.00"), 250, 5, 15, 20, true);

        assertThatCode(() -> ProductActivationHelper.assertCanActivate(active, List.of(complete), 1))
                .doesNotThrowAnyException();

        assertThatThrownBy(() -> ProductActivationHelper.assertCanActivate(active, List.of(complete), 0))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    assertThat(business.getCode()).isEqualTo("product-activation-requirements");
                    assertThat(business.getProperties())
                            .containsEntry("missingRequirements", List.of(ProductActivationHelper.MISSING_IMAGE));
                });
    }

    private static Category category(boolean active) {
        Category category = new Category();
        category.update(null, "Shirts", "shirts", 0, null, null, active);
        return category;
    }

    private static ProductVariant variant(
            BigDecimal price,
            Integer weightGrams,
            Integer heightCm,
            Integer widthCm,
            Integer lengthCm,
            boolean active) {
        return new ProductVariant(
                UUID.randomUUID(),
                "SKU-" + UUID.randomUUID(),
                null,
                "{}",
                price,
                null,
                weightGrams,
                heightCm,
                widthCm,
                lengthCm,
                active);
    }
}
