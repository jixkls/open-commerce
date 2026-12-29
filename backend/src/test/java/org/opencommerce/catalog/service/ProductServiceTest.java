package org.opencommerce.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.opencommerce.catalog.dto.AdminProductImageResponse;
import org.opencommerce.catalog.dto.AdminProductPageResponse;
import org.opencommerce.catalog.dto.AdminProductResponse;
import org.opencommerce.catalog.dto.CreateProductRequest;
import org.opencommerce.catalog.dto.CreateProductVariantRequest;
import org.opencommerce.catalog.dto.ReorderProductImagesRequest;
import org.opencommerce.catalog.dto.UpdateProductRequest;
import org.opencommerce.catalog.dto.UpdateProductStatusRequest;
import org.opencommerce.catalog.dto.UpdateProductVariantRequest;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductImage;
import org.opencommerce.catalog.entity.ProductStatus;
import org.opencommerce.catalog.entity.ProductVariant;
import org.opencommerce.catalog.helper.ProductActivationHelper;
import org.opencommerce.catalog.mapper.ProductMapper;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.opencommerce.catalog.repository.ProductImageRepository;
import org.opencommerce.catalog.repository.ProductQueryRepository.ProductPageSlice;
import org.opencommerce.catalog.repository.ProductRepository;
import org.opencommerce.catalog.repository.ProductVariantRepository;
import org.opencommerce.identity.AdminAuditLog;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.persistence.EntityHistoryReader;
import org.opencommerce.storage.ImageUploadService;
import org.opencommerce.storage.dto.ImageUrls;
import org.opencommerce.storage.dto.StoredImage;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

class ProductServiceTest {

    private ProductRepository productRepository;
    private ProductVariantRepository variantRepository;
    private ProductImageRepository imageRepository;
    private CategoryRepository categoryRepository;
    private ImageUploadService imageUploadService;
    private ProductMapper mapper;
    private EntityHistoryReader historyReader;
    private AdminAuditLog auditLog;
    private ProductService service;

    @BeforeEach
    void setUp() {
        productRepository = mock(ProductRepository.class);
        variantRepository = mock(ProductVariantRepository.class);
        imageRepository = mock(ProductImageRepository.class);
        categoryRepository = mock(CategoryRepository.class);
        imageUploadService = mock(ImageUploadService.class);
        mapper = Mappers.getMapper(ProductMapper.class);
        historyReader = mock(EntityHistoryReader.class);
        auditLog = mock(AdminAuditLog.class);
        service = new ProductService(
                productRepository,
                variantRepository,
                imageRepository,
                categoryRepository,
                imageUploadService,
                mapper,
                historyReader,
                auditLog);
    }

    @Test
    void listReportsRealTotalPagesWhenRequestedPageIsEmpty() {
        when(productRepository.findFiltered(null, null, null, 5, 20))
                .thenReturn(new ProductPageSlice(List.of(), 25L));

        AdminProductPageResponse page = service.list(null, null, null, 5, 20);

        assertThat(page.items()).isEmpty();
        assertThat(page.page()).isEqualTo(5);
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.totalItems()).isEqualTo(25L);
        assertThat(page.totalPages()).isEqualTo(2);
    }

    @Test
    void createSanitizesHtmlCreatesDraftAndRecordsAudit() {
        UUID categoryId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(category(categoryId, true)));
        when(productRepository.saveAndFlush(any(Product.class))).thenAnswer(inv -> {
            Product product = inv.getArgument(0);
            ReflectionTestUtils.setField(product, "id", productId);
            return product;
        });
        when(variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(productId)).thenReturn(List.of());
        when(imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId)).thenReturn(List.of());

        AdminProductResponse response = service.create(new CreateProductRequest(
                categoryId,
                List.of(categoryId),
                "  Camiseta  ",
                "camiseta",
                "<p>Boa</p><script>alert(1)</script>",
                "  ",
                "",
                "61091000",
                "0",
                "5102",
                "102",
                "000001"));

        assertThat(response.id()).isEqualTo(productId);
        assertThat(response.name()).isEqualTo("Camiseta");
        assertThat(response.status()).isEqualTo(ProductStatus.DRAFT);
        assertThat(response.extraCategoryIds()).isEmpty();
        assertThat(response.descriptionHtml()).isEqualTo("<p>Boa</p>");
        assertThat(response.seoTitle()).isNull();
        assertThat(response.missingActivationRequirements()).containsExactly(
                ProductActivationHelper.MISSING_ACTIVE_VARIANT,
                ProductActivationHelper.MISSING_IMAGE);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> afterCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditLog).record(eq("CREATE_PRODUCT"), eq("Product"), eq(productId), isNull(), afterCaptor.capture());
        assertThat(afterCaptor.getValue()).containsEntry("descriptionHtml", "<p>Boa</p>");
    }

    @Test
    void updateSkipsSaveAndAuditWhenUnchangedAndRejectsStaleVersion() {
        UUID categoryId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        Category category = category(categoryId, true);
        Product product = product(productId, categoryId, "Camiseta", "camiseta", ProductStatus.DRAFT, 2L);
        when(productRepository.findForUpdateById(productId)).thenReturn(Optional.of(product));
        when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(category));
        when(variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(productId)).thenReturn(List.of());
        when(imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId)).thenReturn(List.of());

        assertThatThrownBy(() -> service.update(productId, new UpdateProductRequest(
                categoryId, List.of(), "Camiseta", "camiseta", null, null, null, null, null, null, null, null, 1L)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("product-conflict");

        service.update(productId, new UpdateProductRequest(
                categoryId, List.of(), "  Camiseta  ", "camiseta", null, " ", null, null, null, null, null, null, 2L));

        verify(productRepository, never()).saveAndFlush(any());
        verify(auditLog, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void updateRejectsInactiveMainCategoryOnActiveProduct() {
        UUID categoryId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        when(productRepository.findForUpdateById(productId))
                .thenReturn(Optional.of(product(productId, categoryId, "Active", "active", ProductStatus.ACTIVE, 0L)));
        when(categoryRepository.findAllForUpdateByOrderByIdAsc()).thenReturn(List.of(category(categoryId, false)));

        assertThatThrownBy(() -> service.update(productId, new UpdateProductRequest(
                categoryId, List.of(), "Active", "active", null, null, null, null, null, null, null, null, 0L)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getCode()).isEqualTo("product-activation-requirements");
                    assertThat(be.getProperties())
                            .containsEntry("missingRequirements", List.of(ProductActivationHelper.INACTIVE_MAIN_CATEGORY));
                });
    }

    @Test
    void updateStatusRejectsActiveSubcategoryUnderInactiveParent() {
        UUID parentId = UUID.randomUUID();
        UUID childId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        Category inactiveParent = category(parentId, null, false);
        Category activeChild = category(childId, parentId, true);
        Product draft = product(productId, childId, "Draft", "draft", ProductStatus.DRAFT, 0L);

        when(productRepository.findForUpdateById(productId)).thenReturn(Optional.of(draft));
        when(categoryRepository.findAllForUpdateByOrderByIdAsc()).thenReturn(List.of(inactiveParent, activeChild));
        when(variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(productId))
                .thenReturn(List.of(completeVariant(UUID.randomUUID(), productId, "SKU-1", 0L)));
        when(imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId))
                .thenReturn(List.of(image(UUID.randomUUID(), productId, "products/cover", 0)));

        assertThatThrownBy(() -> service.updateStatus(productId, new UpdateProductStatusRequest(ProductStatus.ACTIVE, 0L)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getCode()).isEqualTo("product-activation-requirements");
                    assertThat(be.getProperties())
                            .containsEntry("missingRequirements", List.of(ProductActivationHelper.INACTIVE_MAIN_CATEGORY));
                });
    }

    @Test
    void updateStatusBlocksActivationWhenRequirementsMissingAndArchivesCleanly() {
        UUID categoryId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        Category activeCategory = category(categoryId, true);
        Product draft = product(productId, categoryId, "Draft", "draft", ProductStatus.DRAFT, 0L);
        when(productRepository.findForUpdateById(productId)).thenReturn(Optional.of(draft));
        when(categoryRepository.findAllForUpdateByOrderByIdAsc()).thenReturn(List.of(activeCategory));
        when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(activeCategory));
        when(variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(productId)).thenReturn(List.of());
        when(imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId)).thenReturn(List.of());

        assertThatThrownBy(() -> service.updateStatus(productId, new UpdateProductStatusRequest(ProductStatus.ACTIVE, 0L)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getCode()).isEqualTo("product-activation-requirements");
                    assertThat(be.getProperties().get("missingRequirements"))
                            .isEqualTo(List.of(
                                    ProductActivationHelper.MISSING_ACTIVE_VARIANT,
                                    ProductActivationHelper.MISSING_IMAGE));
                });

        AdminProductResponse archived = service.updateStatus(
                productId, new UpdateProductStatusRequest(ProductStatus.ARCHIVED, 0L));
        assertThat(archived.status()).isEqualTo(ProductStatus.ARCHIVED);
        verify(auditLog).record(eq("UPDATE_PRODUCT_STATUS"), eq("Product"), eq(productId), any(), any());
    }

    @Test
    void variantTranslatesDuplicateSkuAndProtectsActiveProductInvariants() {
        UUID categoryId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        Product active = product(productId, categoryId, "Active", "active", ProductStatus.ACTIVE, 0L);
        ProductVariant existing = completeVariant(variantId, productId, "SKU-1", 0L);

        when(productRepository.findForUpdateById(productId)).thenReturn(Optional.of(active));
        when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(category(categoryId, true)));
        when(variantRepository.findByIdAndProductId(variantId, productId)).thenReturn(Optional.of(existing));
        when(variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(productId)).thenReturn(List.of(existing));
        when(imageRepository.countByProductId(productId)).thenReturn(1L);

        assertThatThrownBy(() -> service.updateVariant(productId, variantId, new UpdateProductVariantRequest(
                "SKU-1", null, Map.of(), new BigDecimal("50.00"), null, 200, 5, 10, 15, false, 0L)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("product-activation-requirements");

        ConstraintViolationException skuViolation = new ConstraintViolationException(
                "dup", new SQLException("unique"), "product_variant_sku_uk");
        when(variantRepository.saveAndFlush(any(ProductVariant.class)))
                .thenThrow(new DataIntegrityViolationException("dup", skuViolation));

        assertThatThrownBy(() -> service.createVariant(productId, new CreateProductVariantRequest(
                "SKU-1", null, Map.of(), new BigDecimal("50.00"), null, 200, 5, 10, 15, true)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("variant-sku-duplicate");
    }

    @Test
    void uploadImageCleansUpStorageOnPersistenceFailure() {
        UUID productId = UUID.randomUUID();
        when(productRepository.findForUpdateById(productId))
                .thenReturn(Optional.of(product(productId, UUID.randomUUID(), "P", "p", ProductStatus.DRAFT, 0L)));
        when(imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId)).thenReturn(List.of());
        when(imageUploadService.upload(eq("products/" + productId), any(), eq("photo.png")))
                .thenReturn(new StoredImage("products/" + productId + "/img1",
                        new ImageUrls("/thumb", "/card", "/zoom")));
        when(imageRepository.saveAndFlush(any(ProductImage.class)))
                .thenThrow(new DataIntegrityViolationException("db error"));

        assertThatThrownBy(() -> service.uploadImage(productId, new byte[]{1, 2, 3}, "photo.png", "Alt"))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(imageUploadService).delete("products/" + productId + "/img1");
    }

    @Test
    void reorderImagesValidatesExactMembershipAndUpdatesOrder() {
        UUID productId = UUID.randomUUID();
        UUID img1Id = UUID.randomUUID();
        UUID img2Id = UUID.randomUUID();
        ProductImage img1 = image(img1Id, productId, "k1", 0);
        ProductImage img2 = image(img2Id, productId, "k2", 1);

        when(productRepository.findForUpdateById(productId))
                .thenReturn(Optional.of(product(productId, UUID.randomUUID(), "P", "p", ProductStatus.DRAFT, 0L)));
        when(imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId)).thenReturn(List.of(img1, img2));
        when(imageUploadService.urlsFor(any())).thenReturn(new ImageUrls("/t", "/c", "/z"));

        assertThatThrownBy(() -> service.reorderImages(productId, new ReorderProductImagesRequest(List.of(img1Id))))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("invalid-image-order");

        assertThatThrownBy(() -> service.reorderImages(
                productId, new ReorderProductImagesRequest(List.of(img1Id, img1Id))))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("invalid-image-order");

        List<AdminProductImageResponse> reordered = service.reorderImages(
                productId, new ReorderProductImagesRequest(List.of(img2Id, img1Id)));

        assertThat(reordered).extracting(AdminProductImageResponse::id).containsExactly(img2Id, img1Id);
        assertThat(img2.getDisplayOrder()).isZero();
        assertThat(img1.getDisplayOrder()).isEqualTo(1);
        verify(auditLog).record(eq("REORDER_PRODUCT_IMAGES"), eq("Product"), eq(productId), any(), any());
    }

    @Test
    void deleteImageBlocksRemovingLastImageOfActiveProductAndDeletesFromStorageOtherwise() {
        UUID productId = UUID.randomUUID();
        UUID imgId = UUID.randomUUID();
        Product active = product(productId, UUID.randomUUID(), "P", "p", ProductStatus.ACTIVE, 0L);
        ProductImage img = image(imgId, productId, "products/k1", 0);

        when(productRepository.findForUpdateById(productId)).thenReturn(Optional.of(active));
        when(imageRepository.findByIdAndProductId(imgId, productId)).thenReturn(Optional.of(img));
        when(imageRepository.countByProductId(productId)).thenReturn(1L);

        assertThatThrownBy(() -> service.deleteImage(productId, imgId))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("product-activation-requirements");
        verify(imageUploadService, never()).delete(any());

        when(imageRepository.countByProductId(productId)).thenReturn(2L);
        when(imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId)).thenReturn(List.of());

        service.deleteImage(productId, imgId);

        verify(imageRepository).delete(img);
        verify(imageUploadService).delete("products/k1");
        verify(auditLog).record(eq("DELETE_PRODUCT_IMAGE"), eq("ProductImage"), eq(imgId), any(), isNull());
    }

    @Test
    void updateVariantPreservesFormattedOptionValuesJsonWhenUnchanged() {
        UUID categoryId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        String formattedJson = "{\"Cor\": \"Preta\", \"Tamanho\": \"M\"}";
        Product draft = product(productId, categoryId, "Draft", "draft", ProductStatus.DRAFT, 0L);
        ProductVariant existing = new ProductVariant(
                productId, "SKU-1", null, formattedJson, new BigDecimal("50.00"), null, 200, 5, 10, 15, true);
        ReflectionTestUtils.setField(existing, "id", variantId);
        ReflectionTestUtils.setField(existing, "version", 0L);

        when(productRepository.findForUpdateById(productId)).thenReturn(Optional.of(draft));
        when(variantRepository.findByIdAndProductId(variantId, productId)).thenReturn(Optional.of(existing));

        service.updateVariant(productId, variantId, new UpdateProductVariantRequest(
                "SKU-1", null, Map.of("Tamanho", "M", "Cor", "Preta"),
                new BigDecimal("50.00"), null, 200, 5, 10, 15, true, 0L));

        assertThat(existing.getOptionValuesJson()).isEqualTo(formattedJson);
        verify(variantRepository, never()).saveAndFlush(any());
        verify(auditLog, never()).record(any(), any(), any(), any(), any());
    }

    private static Category category(UUID id, boolean active) {
        return category(id, null, active);
    }

    private static Category category(UUID id, UUID parentId, boolean active) {
        Category category = new Category();
        category.update(parentId, "Shirts", "shirts", 0, null, null, active);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }

    private static Product product(UUID id, UUID mainCategoryId, String name, String slug, ProductStatus status, long version) {
        Product product = new Product();
        product.updateDetails(mainCategoryId, Set.of(), name, slug, null, null, null, null, null, null, null, null);
        product.changeStatus(status);
        ReflectionTestUtils.setField(product, "id", id);
        ReflectionTestUtils.setField(product, "version", version);
        return product;
    }

    private static ProductVariant completeVariant(UUID id, UUID productId, String sku, long version) {
        ProductVariant variant = new ProductVariant(
                productId, sku, null, "{}", new BigDecimal("50.00"), null, 200, 5, 10, 15, true);
        ReflectionTestUtils.setField(variant, "id", id);
        ReflectionTestUtils.setField(variant, "version", version);
        return variant;
    }

    private static ProductImage image(UUID id, UUID productId, String key, int order) {
        ProductImage image = new ProductImage(productId, key, order, null);
        ReflectionTestUtils.setField(image, "id", id);
        return image;
    }
}
