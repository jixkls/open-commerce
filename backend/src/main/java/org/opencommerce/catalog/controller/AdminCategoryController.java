package org.opencommerce.catalog.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.opencommerce.catalog.dto.AdminCategoryResponse;
import org.opencommerce.catalog.dto.CreateCategoryRequest;
import org.opencommerce.catalog.dto.UpdateCategoryRequest;
import org.opencommerce.catalog.service.CategoryService;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.RequireModule;
import org.opencommerce.shared.persistence.EntityRevision;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@ConditionalOnWebApplication(type = Type.SERVLET)
@RestController
@RequestMapping(path = "/api/admin/categories", produces = MediaType.APPLICATION_JSON_VALUE)
@RequireModule(AdminModule.CATALOG)
public class AdminCategoryController {

    private final CategoryService service;

    public AdminCategoryController(CategoryService service) {
        this.service = service;
    }

    @GetMapping
    List<AdminCategoryResponse> listCategories() {
        return service.list();
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AdminCategoryResponse createCategory(@Valid @RequestBody CreateCategoryRequest request) {
        return service.create(request);
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    AdminCategoryResponse updateCategory(@PathVariable UUID id, @Valid @RequestBody UpdateCategoryRequest request) {
        return service.update(id, request);
    }

    @GetMapping("/{id}/history")
    List<EntityRevision> categoryHistory(@PathVariable UUID id) {
        return service.history(id);
    }
}
