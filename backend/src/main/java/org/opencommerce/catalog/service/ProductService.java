package org.opencommerce.catalog.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.opencommerce.catalog.dto.AdminProductImageResponse;
import org.opencommerce.catalog.dto.AdminProductPageResponse;
import org.opencommerce.catalog.dto.AdminProductResponse;
import org.opencommerce.catalog.dto.AdminProductSummaryResponse;
import org.opencommerce.catalog.dto.AdminProductVariantResponse;
import org.opencommerce.catalog.dto.CreateProductRequest;
import org.opencommerce.catalog.dto.CreateProductVariantRequest;
import org.opencommerce.catalog.dto.ReorderProductImagesRequest;
import org.opencommerce.catalog.dto.UpdateProductImageRequest;
import org.opencommerce.catalog.dto.UpdateProductRequest;
import org.opencommerce.catalog.dto.UpdateProductStatusRequest;
import org.opencommerce.catalog.dto.UpdateProductVariantRequest;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductImage;
import org.opencommerce.catalog.entity.ProductStatus;
import org.opencommerce.catalog.entity.ProductVariant;
import org.opencommerce.catalog.helper.CategoryHierarchyHelper;
import org.opencommerce.catalog.helper.ProductActivationHelper;
import org.opencommerce.catalog.helper.ProductHtmlSanitizer;
import org.opencommerce.catalog.helper.VariantOptionsHelper;
import org.opencommerce.catalog.mapper.ProductMapper;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.opencommerce.catalog.repository.ProductImageRepository;
import org.opencommerce.catalog.repository.ProductQueryRepository.ProductPageSlice;
import org.opencommerce.catalog.repository.ProductRepository;
import org.opencommerce.catalog.repository.ProductVariantRepository;
import org.opencommerce.identity.AdminAuditLog;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.error.NotFoundException;
import org.opencommerce.shared.persistence.ConstraintViolationHelper;
import org.opencommerce.shared.persistence.EntityHistoryReader;
import org.opencommerce.shared.persistence.EntityRevision;
import org.opencommerce.storage.ImageUploadService;
import org.opencommerce.storage.dto.ImageUrls;
import org.opencommerce.storage.dto.StoredImage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final ProductImageRepository imageRepository;
    private final CategoryRepository categoryRepository;
    private final ImageUploadService imageUploadService;
    private final ProductMapper mapper;
    private final EntityHistoryReader historyReader;
    private final AdminAuditLog auditLog;

    public ProductService(
            ProductRepository productRepository,
            ProductVariantRepository variantRepository,
            ProductImageRepository imageRepository,
            CategoryRepository categoryRepository,
            ImageUploadService imageUploadService,
            ProductMapper mapper,
            EntityHistoryReader historyReader,
            AdminAuditLog auditLog) {
        this.productRepository = productRepository;
        this.variantRepository = variantRepository;
        this.imageRepository = imageRepository;
        this.categoryRepository = categoryRepository;
        this.imageUploadService = imageUploadService;
        this.mapper = mapper;
        this.historyReader = historyReader;
        this.auditLog = auditLog;
    }

    @Transactional(readOnly = true)
    public AdminProductPageResponse list(String search, ProductStatus status, UUID categoryId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        ProductPageSlice slice = productRepository.findFiltered(search, status, categoryId, safePage, safeSize);
        int totalPages = (int) Math.ceil((double) slice.totalItems() / safeSize);

        List<Product> products = slice.items();
        if (products.isEmpty()) {
            return new AdminProductPageResponse(List.of(), safePage, safeSize, slice.totalItems(), totalPages);
        }

        List<UUID> productIds = products.stream().map(Product::getId).toList();
        Set<UUID> categoryIds = products.stream().map(Product::getMainCategoryId).collect(Collectors.toSet());

        Map<UUID, String> categoryNames = categoryRepository.findAllById(categoryIds).stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));
        Map<UUID, List<ProductVariant>> variantsByProduct = variantRepository
                .findAllByProductIdInOrderByCreatedAtAscIdAsc(productIds).stream()
                .collect(Collectors.groupingBy(ProductVariant::getProductId));
        Map<UUID, List<ProductImage>> imagesByProduct = imageRepository
                .findAllByProductIdInOrderByDisplayOrderAscIdAsc(productIds).stream()
                .collect(Collectors.groupingBy(ProductImage::getProductId));

        List<AdminProductSummaryResponse> items = products.stream()
                .map(product -> toSummary(
                        product,
                        categoryNames.getOrDefault(product.getMainCategoryId(), ""),
                        variantsByProduct.getOrDefault(product.getId(), List.of()),
                        imagesByProduct.getOrDefault(product.getId(), List.of())))
                .toList();

        return new AdminProductPageResponse(items, safePage, safeSize, slice.totalItems(), totalPages);
    }

    @Transactional(readOnly = true)
    public AdminProductResponse get(UUID id) {
        Product product = findProduct(id);
        Category mainCategory = findCategory(product.getMainCategoryId());
        return toDetailResponse(product, mainCategory);
    }

    @Transactional
    public AdminProductResponse create(CreateProductRequest request) {
        Category mainCategory = findCategory(request.mainCategoryId());
        Set<UUID> extraIds = validateExtraCategories(request.extraCategoryIds(), mainCategory.getId());

        Product product = new Product();
        product.updateDetails(
                mainCategory.getId(),
                extraIds,
                request.name(),
                request.slug(),
                ProductHtmlSanitizer.sanitize(request.descriptionHtml()),
                request.seoTitle(),
                request.seoDescription(),
                request.ncm(),
                request.originCode(),
                request.defaultCfop(),
                request.cstCsosn(),
                request.cClassTrib());

        flushProduct(product);
        auditLog.record("CREATE_PRODUCT", "Product", product.getId(), null, mapper.snapshot(product));
        return toDetailResponse(product, mainCategory);
    }

    @Transactional
    public AdminProductResponse update(UUID id, UpdateProductRequest request) {
        Product product = findProductForUpdate(id);
        assertVersion(request.version(), product.getVersion(), "product-conflict", "The product changed. Reload and try again");

        Category mainCategory;
        if (product.getStatus() == ProductStatus.ACTIVE) {
            List<Category> lockedCategories = categoryRepository.findAllForUpdateByOrderByIdAsc();
            mainCategory = findCategoryIn(request.mainCategoryId(), lockedCategories);
            if (!CategoryHierarchyHelper.isActiveInHierarchy(mainCategory.getId(), lockedCategories)) {
                throw new BusinessException(
                        "product-activation-requirements",
                        "An active product requires an active main category",
                        Map.of("missingRequirements", List.of(ProductActivationHelper.INACTIVE_MAIN_CATEGORY)));
            }
        } else {
            mainCategory = findCategory(request.mainCategoryId());
        }
        Set<UUID> extraIds = validateExtraCategories(request.extraCategoryIds(), mainCategory.getId());

        Map<String, Object> before = mapper.snapshot(product);
        product.updateDetails(
                mainCategory.getId(),
                extraIds,
                request.name(),
                request.slug(),
                ProductHtmlSanitizer.sanitize(request.descriptionHtml()),
                request.seoTitle(),
                request.seoDescription(),
                request.ncm(),
                request.originCode(),
                request.defaultCfop(),
                request.cstCsosn(),
                request.cClassTrib());
        Map<String, Object> after = mapper.snapshot(product);

        if (!after.equals(before)) {
            flushProduct(product);
            auditLog.record("UPDATE_PRODUCT", "Product", product.getId(), before, after);
        }
        return toDetailResponse(product, mainCategory);
    }

    @Transactional
    public AdminProductResponse updateStatus(UUID id, UpdateProductStatusRequest request) {
        Product product = findProductForUpdate(id);
        assertVersion(request.version(), product.getVersion(), "product-conflict", "The product changed. Reload and try again");

        boolean activating = request.status() == ProductStatus.ACTIVE && product.getStatus() != ProductStatus.ACTIVE;
        List<Category> lockedCategories = activating ? categoryRepository.findAllForUpdateByOrderByIdAsc() : null;
        Category mainCategory = activating
                ? findCategoryIn(product.getMainCategoryId(), lockedCategories)
                : findCategory(product.getMainCategoryId());
        if (request.status() == product.getStatus()) {
            return toDetailResponse(product, mainCategory);
        }

        List<ProductVariant> variants = variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(id);
        List<ProductImage> images = imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(id);

        if (request.status() == ProductStatus.ACTIVE) {
            ProductActivationHelper.assertCanActivate(
                    CategoryHierarchyHelper.isActiveInHierarchy(mainCategory.getId(), lockedCategories),
                    variants,
                    images.size());
        }

        Map<String, Object> before = mapper.snapshot(product);
        product.changeStatus(request.status());
        Map<String, Object> after = mapper.snapshot(product);

        flushProduct(product);
        auditLog.record("UPDATE_PRODUCT_STATUS", "Product", product.getId(), before, after);
        return buildDetailResponse(product, mainCategory, variants, images);
    }

    @Transactional(readOnly = true)
    public List<EntityRevision> history(UUID id) {
        findProduct(id);
        return historyReader.read(Product.class, id, mapper::snapshot);
    }

    @Transactional
    public AdminProductVariantResponse createVariant(UUID productId, CreateProductVariantRequest request) {
        Product product = findProductForUpdate(productId);
        String optionValuesJson = VariantOptionsHelper.toCanonicalJson(request.optionValues());
        ProductVariant variant = new ProductVariant(
                productId,
                request.sku(),
                request.gtin(),
                optionValuesJson,
                request.price(),
                request.compareAtPrice(),
                request.weightGrams(),
                request.heightCm(),
                request.widthCm(),
                request.lengthCm(),
                request.active());

        if (product.getStatus() == ProductStatus.ACTIVE && request.active()) {
            Category mainCategory = findCategory(product.getMainCategoryId());
            List<ProductVariant> variantsWithNew = new ArrayList<>(
                    variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(productId));
            variantsWithNew.add(variant);
            long imageCount = imageRepository.countByProductId(productId);
            ProductActivationHelper.assertCanActivate(mainCategory, variantsWithNew, imageCount);
        }

        flushVariant(variant);
        auditLog.record("CREATE_PRODUCT_VARIANT", "ProductVariant", variant.getId(), null, mapper.variantSnapshot(variant));
        return mapper.toVariantResponse(variant);
    }

    @Transactional
    public AdminProductVariantResponse updateVariant(
            UUID productId, UUID variantId, UpdateProductVariantRequest request) {
        Product product = findProductForUpdate(productId);
        ProductVariant variant = findVariant(productId, variantId);
        assertVersion(request.version(), variant.getVersion(), "variant-conflict", "The variant changed. Reload and try again");

        // Load activation check state before mutating the managed variant so Hibernate does not auto-flush outside flushVariant().
        Category mainCategory = null;
        List<ProductVariant> allVariants = null;
        long imageCount = 0L;
        if (product.getStatus() == ProductStatus.ACTIVE) {
            mainCategory = findCategory(product.getMainCategoryId());
            allVariants = variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(productId);
            imageCount = imageRepository.countByProductId(productId);
        }

        String canonicalOptionValues = VariantOptionsHelper.toCanonicalJson(request.optionValues());
        Map<String, String> currentOptions = VariantOptionsHelper.fromJson(variant.getOptionValuesJson());
        Map<String, String> requestedOptions = VariantOptionsHelper.fromJson(canonicalOptionValues);
        String optionValuesJson = currentOptions.equals(requestedOptions)
                ? variant.getOptionValuesJson()
                : canonicalOptionValues;
        Map<String, Object> before = mapper.variantSnapshot(variant);
        variant.update(
                request.sku(),
                request.gtin(),
                optionValuesJson,
                request.price(),
                request.compareAtPrice(),
                request.weightGrams(),
                request.heightCm(),
                request.widthCm(),
                request.lengthCm(),
                request.active());
        Map<String, Object> after = mapper.variantSnapshot(variant);

        if (after.equals(before)) {
            return mapper.toVariantResponse(variant);
        }

        if (product.getStatus() == ProductStatus.ACTIVE) {
            ProductActivationHelper.assertCanActivate(mainCategory, allVariants, imageCount);
        }

        flushVariant(variant);
        auditLog.record("UPDATE_PRODUCT_VARIANT", "ProductVariant", variant.getId(), before, after);
        return mapper.toVariantResponse(variant);
    }

    @Transactional(readOnly = true)
    public List<EntityRevision> variantHistory(UUID productId, UUID variantId) {
        findProduct(productId);
        findVariant(productId, variantId);
        return historyReader.read(ProductVariant.class, variantId, mapper::variantSnapshot);
    }

    @Transactional
    public AdminProductImageResponse uploadImage(
            UUID productId, byte[] rawBytes, String originalFilename, String altText) {
        if (altText != null && altText.strip().length() > 255) {
            throw new BusinessException("invalid-image-alt", "Image alt text must have at most 255 characters");
        }
        findProductForUpdate(productId);
        List<ProductImage> existing = imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId);
        int nextOrder = existing.isEmpty() ? 0 : existing.getLast().getDisplayOrder() + 1;

        StoredImage stored = imageUploadService.upload("products/" + productId, rawBytes, originalFilename);
        scheduleRollbackDelete(stored.storageKey());
        ProductImage image = new ProductImage(productId, stored.storageKey(), nextOrder, altText);
        try {
            imageRepository.saveAndFlush(image);
        } catch (RuntimeException ex) {
            if (!TransactionSynchronizationManager.isSynchronizationActive()) {
                safeDeleteStoredImage(stored.storageKey());
            }
            throw ex;
        }
        auditLog.record("ADD_PRODUCT_IMAGE", "ProductImage", image.getId(), null, mapper.imageSnapshot(image));
        return mapper.toImageResponse(image, stored.urls());
    }

    @Transactional
    public AdminProductImageResponse updateImage(UUID productId, UUID imageId, UpdateProductImageRequest request) {
        findProduct(productId);
        ProductImage image = findImage(productId, imageId);
        assertVersion(request.version(), image.getVersion(), "image-conflict", "The image changed. Reload and try again");

        Map<String, Object> before = mapper.imageSnapshot(image);
        image.updateAltText(request.altText());
        Map<String, Object> after = mapper.imageSnapshot(image);

        if (!after.equals(before)) {
            try {
                imageRepository.saveAndFlush(image);
            } catch (OptimisticLockingFailureException ex) {
                throw new BusinessException("image-conflict", "The image changed. Reload and try again");
            }
            auditLog.record("UPDATE_PRODUCT_IMAGE", "ProductImage", image.getId(), before, after);
        }
        return mapper.toImageResponse(image, imageUploadService.urlsFor(image.getStorageKey()));
    }

    @Transactional
    public List<AdminProductImageResponse> reorderImages(UUID productId, ReorderProductImagesRequest request) {
        findProductForUpdate(productId);
        List<ProductImage> existing = imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId);
        List<UUID> requestedIds = request.imageIds();
        Set<UUID> requestedSet = new HashSet<>(requestedIds);

        if (requestedSet.size() != requestedIds.size() || existing.size() != requestedIds.size()) {
            throw new BusinessException(
                    "invalid-image-order",
                    "Image order must include every product image exactly once");
        }

        Map<UUID, ProductImage> byId = existing.stream()
                .collect(Collectors.toMap(ProductImage::getId, Function.identity()));
        if (!byId.keySet().equals(requestedSet)) {
            throw new BusinessException(
                    "invalid-image-order",
                    "Image order must include every product image exactly once");
        }

        List<String> beforeOrder = existing.stream().map(img -> img.getId().toString()).toList();
        List<String> afterOrder = requestedIds.stream().map(UUID::toString).toList();

        if (!beforeOrder.equals(afterOrder)) {
            for (int i = 0; i < requestedIds.size(); i++) {
                byId.get(requestedIds.get(i)).updateDisplayOrder(i);
            }
            try {
                imageRepository.saveAllAndFlush(existing);
            } catch (OptimisticLockingFailureException ex) {
                throw new BusinessException("image-conflict", "The image changed. Reload and try again");
            }
            auditLog.record(
                    "REORDER_PRODUCT_IMAGES",
                    "Product",
                    productId,
                    Map.of("imageIds", beforeOrder),
                    Map.of("imageIds", afterOrder));
        }

        return requestedIds.stream()
                .map(byId::get)
                .map(img -> mapper.toImageResponse(img, imageUploadService.urlsFor(img.getStorageKey())))
                .toList();
    }

    @Transactional
    public void deleteImage(UUID productId, UUID imageId) {
        Product product = findProductForUpdate(productId);
        ProductImage image = findImage(productId, imageId);

        if (product.getStatus() == ProductStatus.ACTIVE && imageRepository.countByProductId(productId) <= 1) {
            throw new BusinessException(
                    "product-activation-requirements",
                    "An active product must keep at least one image",
                    Map.of("missingRequirements", List.of(ProductActivationHelper.MISSING_IMAGE)));
        }

        Map<String, Object> before = mapper.imageSnapshot(image);
        String storageKey = image.getStorageKey();

        try {
            imageRepository.delete(image);
            imageRepository.flush();

            List<ProductImage> remaining = imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(productId);
            for (int i = 0; i < remaining.size(); i++) {
                remaining.get(i).updateDisplayOrder(i);
            }
            if (!remaining.isEmpty()) {
                imageRepository.saveAllAndFlush(remaining);
            }
        } catch (OptimisticLockingFailureException ex) {
            throw new BusinessException("image-conflict", "The image changed. Reload and try again");
        }

        auditLog.record("DELETE_PRODUCT_IMAGE", "ProductImage", imageId, before, null);
        scheduleStorageDelete(storageKey);
    }

    private void flushProduct(Product product) {
        try {
            productRepository.saveAndFlush(product);
        } catch (OptimisticLockingFailureException ex) {
            throw new BusinessException("product-conflict", "The product changed. Reload and try again");
        } catch (DataIntegrityViolationException ex) {
            if (ConstraintViolationHelper.hasConstraintViolation(ex, "product_slug_uk")) {
                throw new BusinessException("product-slug-duplicate", "This product slug is already in use");
            }
            throw ex;
        }
    }

    private void flushVariant(ProductVariant variant) {
        try {
            variantRepository.saveAndFlush(variant);
        } catch (OptimisticLockingFailureException ex) {
            throw new BusinessException("variant-conflict", "The variant changed. Reload and try again");
        } catch (DataIntegrityViolationException ex) {
            if (ConstraintViolationHelper.hasConstraintViolation(ex, "product_variant_sku_uk")) {
                throw new BusinessException("variant-sku-duplicate", "This variant SKU is already in use");
            }
            throw ex;
        }
    }

    private void scheduleRollbackDelete(String storageKey) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        safeDeleteStoredImage(storageKey);
                    }
                }
            });
        }
    }

    private void scheduleStorageDelete(String storageKey) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    safeDeleteStoredImage(storageKey);
                }
            });
        } else {
            safeDeleteStoredImage(storageKey);
        }
    }

    private void safeDeleteStoredImage(String storageKey) {
        try {
            imageUploadService.delete(storageKey);
        } catch (RuntimeException ex) {
            log.warn("Failed to delete image '{}' from object storage", storageKey, ex);
        }
    }

    private AdminProductSummaryResponse toSummary(
            Product product,
            String mainCategoryName,
            List<ProductVariant> variants,
            List<ProductImage> images) {
        ImageUrls coverUrls = images.isEmpty()
                ? null
                : imageUploadService.urlsFor(images.getFirst().getStorageKey());
        List<ProductVariant> activeVariants = variants.stream().filter(ProductVariant::isActive).toList();
        List<BigDecimal> prices = activeVariants.stream()
                .map(ProductVariant::getPrice)
                .filter(Objects::nonNull)
                .toList();
        BigDecimal minPrice = prices.stream().min(Comparator.naturalOrder()).orElse(null);
        BigDecimal maxPrice = prices.stream().max(Comparator.naturalOrder()).orElse(null);

        return new AdminProductSummaryResponse(
                product.getId(),
                product.getName(),
                product.getSlug(),
                product.getStatus(),
                product.getMainCategoryId(),
                mainCategoryName,
                coverUrls,
                variants.size(),
                activeVariants.size(),
                minPrice,
                maxPrice,
                product.getVersion(),
                product.getUpdatedAt());
    }

    private AdminProductResponse toDetailResponse(Product product, Category mainCategory) {
        List<ProductVariant> variants = variantRepository.findAllByProductIdOrderByCreatedAtAscIdAsc(product.getId());
        List<ProductImage> images = imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(product.getId());
        return buildDetailResponse(product, mainCategory, variants, images);
    }

    private AdminProductResponse buildDetailResponse(
            Product product,
            Category mainCategory,
            List<ProductVariant> variants,
            List<ProductImage> images) {
        List<AdminProductVariantResponse> variantResponses = variants.stream()
                .map(mapper::toVariantResponse)
                .toList();
        List<AdminProductImageResponse> imageResponses = images.stream()
                .map(img -> mapper.toImageResponse(img, imageUploadService.urlsFor(img.getStorageKey())))
                .toList();
        List<String> missing = ProductActivationHelper.missingRequirements(
                isMainCategoryActiveInHierarchy(mainCategory), variants, images.size());
        return mapper.toResponse(product, variantResponses, imageResponses, missing);
    }

    private Set<UUID> validateExtraCategories(List<UUID> requestedExtraIds, UUID mainCategoryId) {
        if (requestedExtraIds == null || requestedExtraIds.isEmpty()) {
            return Set.of();
        }
        Set<UUID> uniqueExtras = new HashSet<>(requestedExtraIds);
        uniqueExtras.remove(mainCategoryId);
        if (uniqueExtras.isEmpty()) {
            return Set.of();
        }
        List<Category> found = categoryRepository.findAllById(uniqueExtras);
        if (found.size() != uniqueExtras.size()) {
            throw new NotFoundException("category-not-found", "Category not found");
        }
        return uniqueExtras;
    }

    private static void assertVersion(Long requestedVersion, long currentVersion, String code, String message) {
        if (!Objects.equals(requestedVersion, currentVersion)) {
            throw new BusinessException(code, message);
        }
    }

    private Product findProduct(UUID id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("product-not-found", "Product not found"));
    }

    private Product findProductForUpdate(UUID id) {
        return productRepository.findForUpdateById(id)
                .orElseThrow(() -> new NotFoundException("product-not-found", "Product not found"));
    }

    private Category findCategory(UUID id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("category-not-found", "Category not found"));
    }

    private static Category findCategoryIn(UUID id, List<Category> categories) {
        return categories.stream()
                .filter(category -> id.equals(category.getId()))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("category-not-found", "Category not found"));
    }

    private boolean isMainCategoryActiveInHierarchy(Category mainCategory) {
        if (mainCategory == null || !mainCategory.isActive()) {
            return false;
        }
        if (mainCategory.getParentId() == null) {
            return true;
        }
        return CategoryHierarchyHelper.isActiveInHierarchy(mainCategory.getId(), categoryRepository.findAll());
    }

    private ProductVariant findVariant(UUID productId, UUID variantId) {
        return variantRepository.findByIdAndProductId(variantId, productId)
                .orElseThrow(() -> new NotFoundException("variant-not-found", "Product variant not found"));
    }

    private ProductImage findImage(UUID productId, UUID imageId) {
        return imageRepository.findByIdAndProductId(imageId, productId)
                .orElseThrow(() -> new NotFoundException("image-not-found", "Product image not found"));
    }
}
