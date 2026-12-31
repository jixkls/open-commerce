package org.opencommerce.catalog.controller;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import org.opencommerce.catalog.dto.StoreCategoryDetailResponse;
import org.opencommerce.catalog.dto.StoreCategoryNodeResponse;
import org.opencommerce.catalog.dto.StoreProductDetailResponse;
import org.opencommerce.catalog.dto.StoreProductPageResponse;
import org.opencommerce.catalog.dto.StoreProductSort;
import org.opencommerce.catalog.service.StoreCatalogCategoryService;
import org.opencommerce.catalog.service.StoreCatalogProductService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@ConditionalOnWebApplication(type = Type.SERVLET)
@RestController
@RequestMapping(path = "/api/store", produces = MediaType.APPLICATION_JSON_VALUE)
public class StoreCatalogController {

    private static final CacheControl PUBLIC_CACHE = CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic();

    private final StoreCatalogCategoryService categoryService;
    private final StoreCatalogProductService productService;

    public StoreCatalogController(
            StoreCatalogCategoryService categoryService,
            StoreCatalogProductService productService) {
        this.categoryService = categoryService;
        this.productService = productService;
    }

    @GetMapping("/categories")
    ResponseEntity<List<StoreCategoryNodeResponse>> listCategories() {
        return ResponseEntity.ok()
                .cacheControl(PUBLIC_CACHE)
                .body(categoryService.listCategories());
    }

    @GetMapping("/categories/{slug}")
    ResponseEntity<StoreCategoryDetailResponse> getCategory(@PathVariable String slug) {
        return ResponseEntity.ok()
                .cacheControl(PUBLIC_CACHE)
                .body(categoryService.getCategoryBySlug(slug));
    }

    @GetMapping("/products")
    ResponseEntity<StoreProductPageResponse> listProducts(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) Boolean inStock,
            @RequestParam(defaultValue = "NEWEST") StoreProductSort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok()
                .cacheControl(PUBLIC_CACHE)
                .body(productService.listProducts(category, search, minPrice, maxPrice, inStock, sort, page, size));
    }

    @GetMapping("/products/{slug}")
    ResponseEntity<StoreProductDetailResponse> getProduct(@PathVariable String slug) {
        return ResponseEntity.ok()
                .cacheControl(PUBLIC_CACHE)
                .body(productService.getProductBySlug(slug));
    }
}
