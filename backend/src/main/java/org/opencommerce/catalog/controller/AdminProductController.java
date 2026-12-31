package org.opencommerce.catalog.controller;

import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.opencommerce.catalog.dto.AdminProductImageResponse;
import org.opencommerce.catalog.dto.AdminProductPageResponse;
import org.opencommerce.catalog.dto.AdminProductResponse;
import org.opencommerce.catalog.dto.AdminProductVariantResponse;
import org.opencommerce.catalog.dto.CreateProductRequest;
import org.opencommerce.catalog.dto.CreateProductVariantRequest;
import org.opencommerce.catalog.dto.ReorderProductImagesRequest;
import org.opencommerce.catalog.dto.UpdateProductImageRequest;
import org.opencommerce.catalog.dto.UpdateProductRequest;
import org.opencommerce.catalog.dto.UpdateProductStatusRequest;
import org.opencommerce.catalog.dto.UpdateProductVariantRequest;
import org.opencommerce.catalog.entity.ProductStatus;
import org.opencommerce.catalog.service.ProductService;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.RequireModule;
import org.opencommerce.shared.persistence.EntityRevision;
import org.opencommerce.storage.error.InvalidImageException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@ConditionalOnWebApplication(type = Type.SERVLET)
@RestController
@RequestMapping(path = "/api/admin/products", produces = MediaType.APPLICATION_JSON_VALUE)
@RequireModule(AdminModule.CATALOG)
public class AdminProductController {

    private final ProductService service;

    public AdminProductController(ProductService service) {
        this.service = service;
    }

    @GetMapping
    AdminProductPageResponse listProducts(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) ProductStatus status,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(search, status, categoryId, page, size);
    }

    @GetMapping("/{id}")
    AdminProductResponse getProduct(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AdminProductResponse createProduct(@Valid @RequestBody CreateProductRequest request) {
        return service.create(request);
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    AdminProductResponse updateProduct(@PathVariable UUID id, @Valid @RequestBody UpdateProductRequest request) {
        return service.update(id, request);
    }

    @PatchMapping(path = "/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    AdminProductResponse updateProductStatus(
            @PathVariable UUID id, @Valid @RequestBody UpdateProductStatusRequest request) {
        return service.updateStatus(id, request);
    }

    @GetMapping("/{id}/history")
    List<EntityRevision> productHistory(@PathVariable UUID id) {
        return service.history(id);
    }

    @PostMapping(path = "/{productId}/variants", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AdminProductVariantResponse createVariant(
            @PathVariable UUID productId, @Valid @RequestBody CreateProductVariantRequest request) {
        return service.createVariant(productId, request);
    }

    @PutMapping(path = "/{productId}/variants/{variantId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    AdminProductVariantResponse updateVariant(
            @PathVariable UUID productId,
            @PathVariable UUID variantId,
            @Valid @RequestBody UpdateProductVariantRequest request) {
        return service.updateVariant(productId, variantId, request);
    }

    @GetMapping("/{productId}/variants/{variantId}/history")
    List<EntityRevision> variantHistory(@PathVariable UUID productId, @PathVariable UUID variantId) {
        return service.variantHistory(productId, variantId);
    }

    @PostMapping(path = "/{productId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AdminProductImageResponse uploadImage(
            @PathVariable UUID productId,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String altText) {
        if (file == null || file.isEmpty()) {
            throw new InvalidImageException("Image file must not be empty");
        }
        try {
            return service.uploadImage(productId, file.getBytes(), file.getOriginalFilename(), altText);
        } catch (IOException ex) {
            throw new InvalidImageException("Could not read uploaded image file");
        }
    }

    @PatchMapping(path = "/{productId}/images/{imageId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    AdminProductImageResponse updateImage(
            @PathVariable UUID productId,
            @PathVariable UUID imageId,
            @Valid @RequestBody UpdateProductImageRequest request) {
        return service.updateImage(productId, imageId, request);
    }

    @PutMapping(path = "/{productId}/images/order", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<AdminProductImageResponse> reorderImages(
            @PathVariable UUID productId, @Valid @RequestBody ReorderProductImagesRequest request) {
        return service.reorderImages(productId, request);
    }

    @DeleteMapping("/{productId}/images/{imageId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteImage(@PathVariable UUID productId, @PathVariable UUID imageId) {
        service.deleteImage(productId, imageId);
    }
}
