package org.opencommerce.catalog.mapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.mapstruct.Mapper;
import org.opencommerce.catalog.dto.AdminProductImageResponse;
import org.opencommerce.catalog.dto.AdminProductResponse;
import org.opencommerce.catalog.dto.AdminProductVariantResponse;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductImage;
import org.opencommerce.catalog.entity.ProductVariant;
import org.opencommerce.catalog.helper.VariantOptionsHelper;
import org.opencommerce.storage.dto.ImageUrls;

@Mapper(componentModel = "spring")
public interface ProductMapper {

    default AdminProductResponse toResponse(
            Product product,
            List<AdminProductVariantResponse> variants,
            List<AdminProductImageResponse> images,
            List<String> missingActivationRequirements) {
        List<UUID> extraIds = product.getExtraCategoryIds().stream()
                .sorted()
                .toList();
        return new AdminProductResponse(
                product.getId(),
                product.getMainCategoryId(),
                extraIds,
                product.getName(),
                product.getSlug(),
                product.getDescriptionHtml(),
                product.getStatus(),
                product.getSeoTitle(),
                product.getSeoDescription(),
                product.getNcm(),
                product.getOriginCode(),
                product.getDefaultCfop(),
                product.getCstCsosn(),
                product.getcClassTrib(),
                product.getVersion(),
                product.getCreatedAt(),
                product.getUpdatedAt(),
                variants,
                images,
                missingActivationRequirements);
    }

    default AdminProductVariantResponse toVariantResponse(ProductVariant variant) {
        return new AdminProductVariantResponse(
                variant.getId(),
                variant.getProductId(),
                variant.getSku(),
                variant.getGtin(),
                VariantOptionsHelper.fromJson(variant.getOptionValuesJson()),
                variant.getPrice(),
                variant.getCompareAtPrice(),
                variant.getWeightGrams(),
                variant.getHeightCm(),
                variant.getWidthCm(),
                variant.getLengthCm(),
                variant.isActive(),
                variant.getVersion());
    }

    default AdminProductImageResponse toImageResponse(ProductImage image, ImageUrls urls) {
        return new AdminProductImageResponse(
                image.getId(),
                image.getStorageKey(),
                urls,
                image.getDisplayOrder(),
                image.getAltText(),
                image.getVersion());
    }

    default Map<String, Object> snapshot(Product product) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("name", product.getName());
        state.put("slug", product.getSlug());
        state.put("mainCategoryId", product.getMainCategoryId());
        state.put("extraCategoryIds", product.getExtraCategoryIds().stream()
                .map(UUID::toString)
                .sorted()
                .toList());
        state.put("descriptionHtml", product.getDescriptionHtml());
        state.put("status", product.getStatus().name());
        state.put("seoTitle", product.getSeoTitle());
        state.put("seoDescription", product.getSeoDescription());
        state.put("ncm", product.getNcm());
        state.put("originCode", product.getOriginCode());
        state.put("defaultCfop", product.getDefaultCfop());
        state.put("cstCsosn", product.getCstCsosn());
        state.put("cClassTrib", product.getcClassTrib());
        return state;
    }

    default Map<String, Object> variantSnapshot(ProductVariant variant) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("sku", variant.getSku());
        state.put("gtin", variant.getGtin());
        state.put("optionValues", VariantOptionsHelper.fromJson(variant.getOptionValuesJson()));
        state.put("price", variant.getPrice());
        state.put("compareAtPrice", variant.getCompareAtPrice());
        state.put("weightGrams", variant.getWeightGrams());
        state.put("heightCm", variant.getHeightCm());
        state.put("widthCm", variant.getWidthCm());
        state.put("lengthCm", variant.getLengthCm());
        state.put("active", variant.isActive());
        return state;
    }

    default Map<String, Object> imageSnapshot(ProductImage image) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("productId", image.getProductId());
        state.put("storageKey", image.getStorageKey());
        state.put("displayOrder", image.getDisplayOrder());
        state.put("altText", image.getAltText());
        return state;
    }
}
