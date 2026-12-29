package org.opencommerce.catalog.service;

import java.util.List;
import org.opencommerce.catalog.dto.StoreCategoryBreadcrumbResponse;
import org.opencommerce.catalog.dto.StoreCategoryDetailResponse;
import org.opencommerce.catalog.dto.StoreCategoryNodeResponse;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.helper.CategoryTreeHelper;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.opencommerce.shared.error.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class StoreCatalogCategoryService {

    private final CategoryRepository repository;

    public StoreCatalogCategoryService(CategoryRepository repository) {
        this.repository = repository;
    }

    public List<StoreCategoryNodeResponse> listCategories() {
        return CategoryTreeHelper.buildActiveTree(repository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc());
    }

    public StoreCategoryDetailResponse getCategoryBySlug(String slug) {
        Category category = repository.findBySlugAndActiveTrue(slug)
                .orElseThrow(() -> new NotFoundException("category-not-found", "Category not found"));
        List<Category> activeCategories = repository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc();
        List<StoreCategoryBreadcrumbResponse> breadcrumbs =
                CategoryTreeHelper.buildBreadcrumbs(category.getId(), activeCategories);
        if (breadcrumbs.isEmpty()) {
            throw new NotFoundException("category-not-found", "Category not found");
        }
        List<StoreCategoryNodeResponse> children =
                CategoryTreeHelper.buildActiveChildren(category.getId(), activeCategories);
        return new StoreCategoryDetailResponse(
                category.getId(),
                category.getName(),
                category.getSlug(),
                category.getSeoTitle(),
                category.getSeoDescription(),
                breadcrumbs,
                children);
    }
}
