package org.opencommerce.catalog.service;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.opencommerce.catalog.dto.StoreCategoryBreadcrumbResponse;
import org.opencommerce.catalog.dto.StoreProductDetailResponse;
import org.opencommerce.catalog.dto.StoreProductImageResponse;
import org.opencommerce.catalog.dto.StoreProductPageResponse;
import org.opencommerce.catalog.dto.StoreProductSort;
import org.opencommerce.catalog.dto.StoreProductSummaryResponse;
import org.opencommerce.catalog.dto.StoreProductVariantResponse;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductImage;
import org.opencommerce.catalog.entity.ProductStatus;
import org.opencommerce.catalog.entity.ProductVariant;
import org.opencommerce.catalog.helper.CategoryTreeHelper;
import org.opencommerce.catalog.helper.VariantOptionsHelper;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.opencommerce.catalog.repository.ProductImageRepository;
import org.opencommerce.catalog.repository.ProductQueryRepository.ProductPageSlice;
import org.opencommerce.catalog.repository.ProductQueryRepository.PublicCatalogFilter;
import org.opencommerce.catalog.repository.ProductRepository;
import org.opencommerce.catalog.repository.ProductVariantRepository;
import org.opencommerce.shared.error.NotFoundException;
import org.opencommerce.storage.ImageUploadService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class StoreCatalogProductService {

    private static final int MAX_PAGE_SIZE = 100;

    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final ProductImageRepository imageRepository;
    private final CategoryRepository categoryRepository;
    private final ImageUploadService imageUploadService;

    public StoreCatalogProductService(
            ProductRepository productRepository,
            ProductVariantRepository variantRepository,
            ProductImageRepository imageRepository,
            CategoryRepository categoryRepository,
            ImageUploadService imageUploadService) {
        this.productRepository = productRepository;
        this.variantRepository = variantRepository;
        this.imageRepository = imageRepository;
        this.categoryRepository = categoryRepository;
        this.imageUploadService = imageUploadService;
    }

    public StoreProductPageResponse listProducts(
            String categorySlug,
            String search,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Boolean inStock,
            StoreProductSort sort,
            int page,
            int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        StoreProductSort effectiveSort = sort == null ? StoreProductSort.NEWEST : sort;

        if ((minPrice != null && minPrice.signum() < 0) || (maxPrice != null && maxPrice.signum() < 0)) {
            return emptyPage(safePage, safeSize);
        }
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            return emptyPage(safePage, safeSize);
        }

        // Accepted in the public contract; prior to F2-7 (Stock), all active priced variants are treated as in stock.
        boolean ignoredInStock = Boolean.TRUE.equals(inStock);
        if (ignoredInStock) {
            // No-op until F2-7 wires inventory availability.
        }

        List<Category> activeCategories = categoryRepository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc();
        Set<UUID> reachableIds = CategoryTreeHelper.collectActiveReachableIds(activeCategories);
        if (reachableIds.isEmpty()) {
            return emptyPage(safePage, safeSize);
        }

        Set<UUID> categoryFilterIds = null;
        if (categorySlug != null && !categorySlug.isBlank()) {
            String trimmedSlug = categorySlug.trim();
            Category targetCategory = activeCategories.stream()
                    .filter(category -> category.getSlug().equals(trimmedSlug))
                    .findFirst()
                    .orElse(null);
            if (targetCategory == null) {
                return emptyPage(safePage, safeSize);
            }
            categoryFilterIds = CategoryTreeHelper.collectActiveDescendantIds(targetCategory.getId(), activeCategories);
            if (categoryFilterIds.isEmpty()) {
                return emptyPage(safePage, safeSize);
            }
        }

        PublicCatalogFilter filter = new PublicCatalogFilter(
                reachableIds, categoryFilterIds, search, minPrice, maxPrice, effectiveSort);
        ProductPageSlice slice = productRepository.findPublicCatalog(filter, safePage, safeSize);
        int totalPages = (int) Math.ceil((double) slice.totalItems() / safeSize);

        List<Product> products = slice.items();
        if (products.isEmpty()) {
            return new StoreProductPageResponse(List.of(), safePage, safeSize, slice.totalItems(), totalPages);
        }

        List<UUID> productIds = products.stream().map(Product::getId).toList();
        Map<UUID, Category> categoriesById = activeCategories.stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
        Map<UUID, List<ProductVariant>> variantsByProduct = variantRepository
                .findAllByProductIdInOrderByCreatedAtAscIdAsc(productIds).stream()
                .collect(Collectors.groupingBy(ProductVariant::getProductId));
        Map<UUID, List<ProductImage>> imagesByProduct = imageRepository
                .findAllByProductIdInOrderByDisplayOrderAscIdAsc(productIds).stream()
                .collect(Collectors.groupingBy(ProductImage::getProductId));

        List<StoreProductSummaryResponse> items = products.stream()
                .map(product -> toSummary(
                        product,
                        categoriesById.get(product.getMainCategoryId()),
                        variantsByProduct.getOrDefault(product.getId(), List.of()),
                        imagesByProduct.getOrDefault(product.getId(), List.of())))
                .filter(Objects::nonNull)
                .toList();

        return new StoreProductPageResponse(items, safePage, safeSize, slice.totalItems(), totalPages);
    }

    public StoreProductDetailResponse getProductBySlug(String slug) {
        Product product = productRepository.findBySlugAndStatus(slug, ProductStatus.ACTIVE)
                .orElseThrow(StoreCatalogProductService::productNotFound);

        List<Category> activeCategories = categoryRepository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc();
        List<StoreCategoryBreadcrumbResponse> breadcrumbs =
                CategoryTreeHelper.buildBreadcrumbs(product.getMainCategoryId(), activeCategories);
        if (breadcrumbs.isEmpty()) {
            throw productNotFound();
        }

        List<ProductVariant> activeVariants = variantRepository
                .findAllByProductIdOrderByCreatedAtAscIdAsc(product.getId()).stream()
                .filter(StoreCatalogProductService::isSellableVariant)
                .toList();
        if (activeVariants.isEmpty()) {
            throw productNotFound();
        }

        List<StoreProductImageResponse> images = imageRepository
                .findAllByProductIdOrderByDisplayOrderAscIdAsc(product.getId()).stream()
                .map(this::toImageResponse)
                .toList();

        List<StoreProductVariantResponse> variantResponses = activeVariants.stream()
                .map(StoreCatalogProductService::toVariantResponse)
                .toList();

        StoreCategoryBreadcrumbResponse mainCategory = breadcrumbs.getLast();
        return new StoreProductDetailResponse(
                product.getId(),
                product.getName(),
                product.getSlug(),
                product.getDescriptionHtml(),
                product.getSeoTitle(),
                product.getSeoDescription(),
                mainCategory,
                breadcrumbs,
                images,
                variantResponses,
                product.getUpdatedAt());
    }

    private StoreProductSummaryResponse toSummary(
            Product product,
            Category mainCategory,
            List<ProductVariant> variants,
            List<ProductImage> images) {
        if (mainCategory == null) {
            return null;
        }
        List<ProductVariant> sellableVariants = variants.stream()
                .filter(StoreCatalogProductService::isSellableVariant)
                .toList();
        if (sellableVariants.isEmpty()) {
            return null;
        }

        BigDecimal minPrice = sellableVariants.stream()
                .map(ProductVariant::getPrice)
                .min(Comparator.naturalOrder())
                .orElseThrow();
        BigDecimal maxPrice = sellableVariants.stream()
                .map(ProductVariant::getPrice)
                .max(Comparator.naturalOrder())
                .orElseThrow();
        BigDecimal compareAtPrice = sellableVariants.stream()
                .filter(variant -> variant.getPrice().compareTo(minPrice) == 0)
                .map(ProductVariant::getCompareAtPrice)
                .filter(value -> value != null && value.compareTo(minPrice) > 0)
                .max(Comparator.naturalOrder())
                .orElse(null);

        StoreProductImageResponse primaryImage = images.isEmpty() ? null : toImageResponse(images.getFirst());
        StoreCategoryBreadcrumbResponse categoryRef = new StoreCategoryBreadcrumbResponse(
                mainCategory.getId(), mainCategory.getName(), mainCategory.getSlug());

        return new StoreProductSummaryResponse(
                product.getId(),
                product.getName(),
                product.getSlug(),
                categoryRef,
                primaryImage,
                minPrice,
                maxPrice,
                compareAtPrice,
                true);
    }

    private StoreProductImageResponse toImageResponse(ProductImage image) {
        return new StoreProductImageResponse(
                image.getId(),
                imageUploadService.urlsFor(image.getStorageKey()),
                image.getDisplayOrder(),
                image.getAltText());
    }

    private static StoreProductVariantResponse toVariantResponse(ProductVariant variant) {
        return new StoreProductVariantResponse(
                variant.getId(),
                variant.getSku(),
                variant.getGtin(),
                VariantOptionsHelper.fromJson(variant.getOptionValuesJson()),
                variant.getPrice(),
                variant.getCompareAtPrice(),
                true);
    }

    private static boolean isSellableVariant(ProductVariant variant) {
        return variant.isActive() && variant.getPrice() != null;
    }

    private static StoreProductPageResponse emptyPage(int page, int size) {
        return new StoreProductPageResponse(List.of(), page, size, 0L, 0);
    }

    private static NotFoundException productNotFound() {
        return new NotFoundException("product-not-found", "Product not found");
    }
}
