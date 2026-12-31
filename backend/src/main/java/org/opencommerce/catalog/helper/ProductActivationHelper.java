package org.opencommerce.catalog.helper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.entity.ProductVariant;
import org.opencommerce.shared.error.BusinessException;

public final class ProductActivationHelper {

    public static final String MISSING_ACTIVE_VARIANT = "MISSING_ACTIVE_VARIANT";
    public static final String MISSING_VARIANT_PRICE = "MISSING_VARIANT_PRICE";
    public static final String MISSING_VARIANT_WEIGHT = "MISSING_VARIANT_WEIGHT";
    public static final String MISSING_VARIANT_DIMENSIONS = "MISSING_VARIANT_DIMENSIONS";
    public static final String MISSING_IMAGE = "MISSING_IMAGE";
    public static final String INACTIVE_MAIN_CATEGORY = "INACTIVE_MAIN_CATEGORY";

    private ProductActivationHelper() {
    }

    public static List<String> missingRequirements(
            Category mainCategory,
            List<ProductVariant> variants,
            long imageCount) {
        return missingRequirements(mainCategory != null && mainCategory.isActive(), variants, imageCount);
    }

    public static List<String> missingRequirements(
            boolean mainCategoryActive,
            List<ProductVariant> variants,
            long imageCount) {
        List<String> missing = new ArrayList<>();
        if (!mainCategoryActive) {
            missing.add(INACTIVE_MAIN_CATEGORY);
        }

        List<ProductVariant> activeVariants = variants == null
                ? List.of()
                : variants.stream().filter(ProductVariant::isActive).toList();

        if (activeVariants.isEmpty()) {
            missing.add(MISSING_ACTIVE_VARIANT);
        } else {
            boolean missingPrice = activeVariants.stream().anyMatch(v -> v.getPrice() == null);
            if (missingPrice) {
                missing.add(MISSING_VARIANT_PRICE);
            }
            boolean missingWeight = activeVariants.stream()
                    .anyMatch(v -> v.getWeightGrams() == null || v.getWeightGrams() <= 0);
            if (missingWeight) {
                missing.add(MISSING_VARIANT_WEIGHT);
            }
            boolean missingDimensions = activeVariants.stream()
                    .anyMatch(v -> isNonPositive(v.getHeightCm())
                            || isNonPositive(v.getWidthCm())
                            || isNonPositive(v.getLengthCm()));
            if (missingDimensions) {
                missing.add(MISSING_VARIANT_DIMENSIONS);
            }
        }

        if (imageCount <= 0) {
            missing.add(MISSING_IMAGE);
        }
        return List.copyOf(missing);
    }

    public static void assertCanActivate(
            Category mainCategory,
            List<ProductVariant> variants,
            long imageCount) {
        assertCanActivate(mainCategory != null && mainCategory.isActive(), variants, imageCount);
    }

    public static void assertCanActivate(
            boolean mainCategoryActive,
            List<ProductVariant> variants,
            long imageCount) {
        List<String> missing = missingRequirements(mainCategoryActive, variants, imageCount);
        if (!missing.isEmpty()) {
            throw new BusinessException(
                    "product-activation-requirements",
                    "Product does not meet all requirements to be active",
                    Map.of("missingRequirements", missing));
        }
    }

    private static boolean isNonPositive(Integer value) {
        return value == null || value <= 0;
    }
}
