package org.opencommerce.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.catalog.dto.StoreCategoryBreadcrumbResponse;
import org.opencommerce.catalog.dto.StoreProductDetailResponse;
import org.opencommerce.catalog.dto.StoreProductPageResponse;
import org.opencommerce.catalog.dto.StoreProductSort;
import org.opencommerce.catalog.dto.StoreProductSummaryResponse;
import org.opencommerce.catalog.dto.StoreProductVariantResponse;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductImage;
import org.opencommerce.catalog.entity.ProductStatus;
import org.opencommerce.catalog.entity.ProductVariant;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.opencommerce.catalog.repository.ProductImageRepository;
import org.opencommerce.catalog.repository.ProductQueryRepository.ProductPageSlice;
import org.opencommerce.catalog.repository.ProductQueryRepository.PublicCatalogFilter;
import org.opencommerce.catalog.repository.ProductRepository;
import org.opencommerce.catalog.repository.ProductVariantRepository;
import org.opencommerce.shared.error.NotFoundException;
import org.opencommerce.storage.ImageUploadService;
import org.opencommerce.storage.dto.ImageUrls;
import org.springframework.test.util.ReflectionTestUtils;

class StoreCatalogProductServiceTest {

    private ProductRepository productRepository;
    private ProductVariantRepository variantRepository;
    private ProductImageRepository imageRepository;
    private CategoryRepository categoryRepository;
    private ImageUploadService imageUploadService;
    private StoreCatalogProductService service;

    @BeforeEach
    void setUp() {
        productRepository = mock(ProductRepository.class);
        variantRepository = mock(ProductVariantRepository.class);
        imageRepository = mock(ProductImageRepository.class);
        categoryRepository = mock(CategoryRepository.class);
        imageUploadService = mock(ImageUploadService.class);
        service = new StoreCatalogProductService(
                productRepository, variantRepository, imageRepository, categoryRepository, imageUploadService);
    }

    @Test
    void listProductsMapsPriceRangeCompareAtPrimaryImageAndPagination() {
        UUID rootId = UUID.randomUUID();
        UUID shirtsId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID imageId = UUID.randomUUID();

        Category root = category(rootId, null, "Clothes", "clothes", 0, true);
        Category shirts = category(shirtsId, rootId, "Shirts", "shirts", 0, true);
        Product product = product(productId, shirtsId, Set.of(), "Cotton Shirt", "cotton-shirt", ProductStatus.ACTIVE);

        ProductVariant cheapActive = variant(
                productId, "SHIRT-S", null, "{\"size\":\"S\"}",
                new BigDecimal("79.90"), new BigDecimal("99.90"), true);
        ProductVariant cheapHigherCompare = variant(
                productId, "SHIRT-M", null, "{\"size\":\"M\"}",
                new BigDecimal("79.90"), new BigDecimal("119.90"), true);
        ProductVariant expensiveActive = variant(
                productId, "SHIRT-L", null, "{\"size\":\"L\"}",
                new BigDecimal("99.90"), null, true);
        ProductVariant inactiveCheapest = variant(
                productId, "SHIRT-XS", null, "{\"size\":\"XS\"}",
                new BigDecimal("10.00"), new BigDecimal("500.00"), false);
        ProductVariant unpricedActive = variant(
                productId, "SHIRT-XL", null, "{\"size\":\"XL\"}",
                null, null, true);

        ProductImage firstImage = image(imageId, productId, "products/1/first", 0, "Front view");
        ImageUrls urls = new ImageUrls("/media/thumb.webp", "/media/card.webp", "/media/zoom.webp");

        when(categoryRepository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc()).thenReturn(List.of(root, shirts));
        when(productRepository.findPublicCatalog(any(PublicCatalogFilter.class), anyInt(), anyInt()))
                .thenReturn(new ProductPageSlice(List.of(product), 25L));
        when(variantRepository.findAllByProductIdInOrderByCreatedAtAscIdAsc(List.of(productId)))
                .thenReturn(List.of(cheapActive, cheapHigherCompare, expensiveActive, inactiveCheapest, unpricedActive));
        when(imageRepository.findAllByProductIdInOrderByDisplayOrderAscIdAsc(List.of(productId)))
                .thenReturn(List.of(firstImage));
        when(imageUploadService.urlsFor("products/1/first")).thenReturn(urls);

        StoreProductPageResponse page = service.listProducts(
                "clothes", "cotton", new BigDecimal("50.00"), new BigDecimal("150.00"),
                true, StoreProductSort.PRICE_ASC, 0, 12);

        assertThat(page.page()).isEqualTo(0);
        assertThat(page.size()).isEqualTo(12);
        assertThat(page.totalItems()).isEqualTo(25L);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.items()).hasSize(1);

        StoreProductSummaryResponse item = page.items().getFirst();
        assertThat(item.id()).isEqualTo(productId);
        assertThat(item.slug()).isEqualTo("cotton-shirt");
        assertThat(item.mainCategory().slug()).isEqualTo("shirts");
        assertThat(item.minPrice()).isEqualByComparingTo("79.90");
        assertThat(item.maxPrice()).isEqualByComparingTo("99.90");
        assertThat(item.compareAtPrice()).isEqualByComparingTo("119.90");
        assertThat(item.inStock()).isTrue();
        assertThat(item.primaryImage()).isNotNull();
        assertThat(item.primaryImage().id()).isEqualTo(imageId);
        assertThat(item.primaryImage().urls()).isEqualTo(urls);
        assertThat(item.primaryImage().altText()).isEqualTo("Front view");
    }

    @Test
    void listProductsReturnsEmptyWithoutQueryingProductsForUnknownOrOrphanCategory() {
        UUID inactiveParentId = UUID.randomUUID();
        UUID orphanId = UUID.randomUUID();
        Category orphan = category(orphanId, inactiveParentId, "Orphan", "orphan", 0, true);
        when(categoryRepository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc()).thenReturn(List.of(orphan));

        StoreProductPageResponse emptyForOrphan = service.listProducts(
                "orphan", null, null, null, null, StoreProductSort.NEWEST, 0, 12);
        StoreProductPageResponse emptyForMissing = service.listProducts(
                "missing", null, null, null, null, StoreProductSort.NEWEST, 0, 12);

        assertThat(emptyForOrphan.items()).isEmpty();
        assertThat(emptyForOrphan.totalItems()).isZero();
        assertThat(emptyForMissing.items()).isEmpty();
        verify(productRepository, never()).findPublicCatalog(any(), anyInt(), anyInt());
    }

    @Test
    void listProductsReturnsEmptyWhenMinPriceExceedsMaxPriceOrNegative() {
        StoreProductPageResponse inverted = service.listProducts(
                null, null, new BigDecimal("200.00"), new BigDecimal("50.00"),
                null, StoreProductSort.NEWEST, 0, 12);
        StoreProductPageResponse negative = service.listProducts(
                null, null, new BigDecimal("-1.00"), null,
                null, StoreProductSort.NEWEST, 0, 12);

        assertThat(inverted.items()).isEmpty();
        assertThat(inverted.totalItems()).isZero();
        assertThat(negative.items()).isEmpty();
        verify(categoryRepository, never()).findAllByActiveTrueOrderByDisplayOrderAscNameAsc();
        verify(productRepository, never()).findPublicCatalog(any(), anyInt(), anyInt());
    }

    @Test
    void getProductBySlugReturnsDetailWithBreadcrumbsImagesAndOnlyActivePricedVariants() {
        UUID rootId = UUID.randomUUID();
        UUID shirtsId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID activeVariantId = UUID.randomUUID();
        UUID imageId = UUID.randomUUID();

        Category root = category(rootId, null, "Clothes", "clothes", 0, true);
        Category shirts = category(shirtsId, rootId, "Shirts", "shirts", 0, true);
        Product product = product(productId, shirtsId, Set.of(), "Cotton Shirt", "cotton-shirt", ProductStatus.ACTIVE);
        ProductVariant activeVariant = variant(
                productId, "SHIRT-M", "7891234567890", "{\"size\":\"M\",\"color\":\"Blue\"}",
                new BigDecimal("89.90"), new BigDecimal("109.90"), true);
        ReflectionTestUtils.setField(activeVariant, "id", activeVariantId);
        ProductVariant inactiveVariant = variant(
                productId, "SHIRT-OLD", null, "{\"size\":\"OLD\"}",
                new BigDecimal("49.90"), null, false);
        ProductVariant unpricedVariant = variant(
                productId, "SHIRT-NOPRICE", null, "{}",
                null, null, true);
        ProductImage firstImage = image(imageId, productId, "products/1/cover", 0, "Cover");
        ImageUrls urls = new ImageUrls("/media/t.webp", "/media/c.webp", "/media/z.webp");

        when(productRepository.findBySlugAndStatus("cotton-shirt", ProductStatus.ACTIVE))
                .thenReturn(Optional.of(product));
        when(categoryRepository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc()).thenReturn(List.of(root, shirts));
        when(variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(productId))
                .thenReturn(List.of(activeVariant, inactiveVariant, unpricedVariant));
        when(imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId))
                .thenReturn(List.of(firstImage));
        when(imageUploadService.urlsFor("products/1/cover")).thenReturn(urls);

        StoreProductDetailResponse detail = service.getProductBySlug("cotton-shirt");

        assertThat(detail.id()).isEqualTo(productId);
        assertThat(detail.slug()).isEqualTo("cotton-shirt");
        assertThat(detail.mainCategory().slug()).isEqualTo("shirts");
        assertThat(detail.breadcrumbs()).extracting(StoreCategoryBreadcrumbResponse::slug)
                .containsExactly("clothes", "shirts");
        assertThat(detail.images()).hasSize(1);
        assertThat(detail.images().getFirst().urls()).isEqualTo(urls);
        assertThat(detail.variants()).hasSize(1);
        StoreProductVariantResponse variantResponse = detail.variants().getFirst();
        assertThat(variantResponse.id()).isEqualTo(activeVariantId);
        assertThat(variantResponse.sku()).isEqualTo("SHIRT-M");
        assertThat(variantResponse.gtin()).isEqualTo("7891234567890");
        assertThat(variantResponse.optionValues()).isEqualTo(Map.of("size", "M", "color", "Blue"));
        assertThat(variantResponse.price()).isEqualByComparingTo("89.90");
        assertThat(variantResponse.compareAtPrice()).isEqualByComparingTo("109.90");
        assertThat(variantResponse.inStock()).isTrue();
    }

    @Test
    void getProductBySlugThrowsNotFoundWhenMissingDraftOrInactive() {
        when(productRepository.findBySlugAndStatus("draft-item", ProductStatus.ACTIVE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getProductBySlug("draft-item"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("product-not-found");
    }

    @Test
    void getProductBySlugThrowsNotFoundWhenCategoryOrAncestorInactive() {
        UUID inactiveParentId = UUID.randomUUID();
        UUID orphanId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        Product product = product(productId, orphanId, Set.of(), "Orphan Product", "orphan-product", ProductStatus.ACTIVE);
        Category orphan = category(orphanId, inactiveParentId, "Orphan", "orphan", 0, true);

        when(productRepository.findBySlugAndStatus("orphan-product", ProductStatus.ACTIVE))
                .thenReturn(Optional.of(product));
        when(categoryRepository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc()).thenReturn(List.of(orphan));

        assertThatThrownBy(() -> service.getProductBySlug("orphan-product"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("product-not-found");
    }

    @Test
    void getProductBySlugThrowsNotFoundWhenNoActivePricedVariantExists() {
        UUID rootId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        Category root = category(rootId, null, "Clothes", "clothes", 0, true);
        Product product = product(productId, rootId, Set.of(), "Unavailable", "unavailable", ProductStatus.ACTIVE);
        ProductVariant inactive = variant(productId, "SKU-1", null, "{}", new BigDecimal("50.00"), null, false);
        ProductVariant unpriced = variant(productId, "SKU-2", null, "{}", null, null, true);

        when(productRepository.findBySlugAndStatus("unavailable", ProductStatus.ACTIVE))
                .thenReturn(Optional.of(product));
        when(categoryRepository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc()).thenReturn(List.of(root));
        when(variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(productId))
                .thenReturn(List.of(inactive, unpriced));

        assertThatThrownBy(() -> service.getProductBySlug("unavailable"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("product-not-found");
    }

    private static Category category(
            UUID id, UUID parentId, String name, String slug, int displayOrder, boolean active) {
        Category category = new Category();
        category.update(parentId, name, slug, displayOrder, null, null, active);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }

    private static Product product(
            UUID id, UUID mainCategoryId, Set<UUID> extraCategoryIds, String name, String slug, ProductStatus status) {
        Product product = new Product();
        product.updateDetails(
                mainCategoryId, extraCategoryIds, name, slug, "<p>Description</p>",
                "SEO " + name, "SEO desc", "61091000", "0", "5102", "102", "000001");
        product.changeStatus(status);
        ReflectionTestUtils.setField(product, "id", id);
        ReflectionTestUtils.setField(product, "updatedAt", Instant.parse("2026-12-30T12:00:00Z"));
        return product;
    }

    private static ProductVariant variant(
            UUID productId, String sku, String gtin, String optionsJson,
            BigDecimal price, BigDecimal compareAtPrice, boolean active) {
        return new ProductVariant(
                productId, sku, gtin, optionsJson, price, compareAtPrice, 300, 10, 20, 30, active);
    }

    private static ProductImage image(UUID id, UUID productId, String storageKey, int displayOrder, String altText) {
        ProductImage image = new ProductImage(productId, storageKey, displayOrder, altText);
        ReflectionTestUtils.setField(image, "id", id);
        return image;
    }
}
