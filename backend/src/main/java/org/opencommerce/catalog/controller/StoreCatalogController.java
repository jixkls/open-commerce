package org.opencommerce.catalog.controller;

import java.time.Duration;
import java.util.List;
import org.opencommerce.catalog.dto.StoreCategoryDetailResponse;
import org.opencommerce.catalog.dto.StoreCategoryNodeResponse;
import org.opencommerce.catalog.service.StoreCatalogCategoryService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@ConditionalOnWebApplication(type = Type.SERVLET)
@RestController
@RequestMapping(path = "/api/store", produces = MediaType.APPLICATION_JSON_VALUE)
public class StoreCatalogController {

    private static final CacheControl PUBLIC_CACHE = CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic();

    private final StoreCatalogCategoryService categoryService;

    public StoreCatalogController(StoreCatalogCategoryService categoryService) {
        this.categoryService = categoryService;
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
}
