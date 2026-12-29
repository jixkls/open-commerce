package org.opencommerce.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.catalog.dto.StoreCategoryBreadcrumbResponse;
import org.opencommerce.catalog.dto.StoreCategoryDetailResponse;
import org.opencommerce.catalog.dto.StoreCategoryNodeResponse;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.opencommerce.shared.error.NotFoundException;
import org.springframework.test.util.ReflectionTestUtils;

class StoreCatalogCategoryServiceTest {

    private CategoryRepository repository;
    private StoreCatalogCategoryService service;

    @BeforeEach
    void setUp() {
        repository = mock(CategoryRepository.class);
        service = new StoreCatalogCategoryService(repository);
    }

    @Test
    void listCategoriesReturnsActiveTreeExcludingOrphans() {
        UUID rootId = UUID.randomUUID();
        UUID childId = UUID.randomUUID();
        UUID inactiveParentId = UUID.randomUUID();
        UUID orphanId = UUID.randomUUID();

        when(repository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc()).thenReturn(List.of(
                category(rootId, null, "Clothes", "clothes", 0, "SEO Clothes", "Buy clothes", true),
                category(childId, rootId, "Shirts", "shirts", 0, null, null, true),
                category(orphanId, inactiveParentId, "Orphan", "orphan", 0, null, null, true)));

        List<StoreCategoryNodeResponse> tree = service.listCategories();

        assertThat(tree).hasSize(1);
        assertThat(tree.get(0).slug()).isEqualTo("clothes");
        assertThat(tree.get(0).seoTitle()).isEqualTo("SEO Clothes");
        assertThat(tree.get(0).seoDescription()).isEqualTo("Buy clothes");
        assertThat(tree.get(0).children()).extracting(StoreCategoryNodeResponse::slug)
                .containsExactly("shirts");
    }

    @Test
    void getCategoryBySlugReturnsBreadcrumbsAndActiveChildren() {
        UUID rootId = UUID.randomUUID();
        UUID shirtsId = UUID.randomUUID();
        UUID tshirtsId = UUID.randomUUID();
        Category shirts = category(shirtsId, rootId, "Shirts", "shirts", 0, "Shirts SEO", "Shirts desc", true);

        when(repository.findBySlugAndActiveTrue("shirts")).thenReturn(Optional.of(shirts));
        when(repository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc()).thenReturn(List.of(
                category(rootId, null, "Clothes", "clothes", 0, null, null, true),
                shirts,
                category(tshirtsId, shirtsId, "T-Shirts", "t-shirts", 0, null, null, true)));

        StoreCategoryDetailResponse detail = service.getCategoryBySlug("shirts");

        assertThat(detail.id()).isEqualTo(shirtsId);
        assertThat(detail.slug()).isEqualTo("shirts");
        assertThat(detail.seoTitle()).isEqualTo("Shirts SEO");
        assertThat(detail.seoDescription()).isEqualTo("Shirts desc");
        assertThat(detail.breadcrumbs()).extracting(StoreCategoryBreadcrumbResponse::slug)
                .containsExactly("clothes", "shirts");
        assertThat(detail.children()).extracting(StoreCategoryNodeResponse::slug)
                .containsExactly("t-shirts");
    }

    @Test
    void getCategoryBySlugThrowsNotFoundWhenMissingOrInactive() {
        when(repository.findBySlugAndActiveTrue("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getCategoryBySlug("missing"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("category-not-found");

        verify(repository, never()).findAllByActiveTrueOrderByDisplayOrderAscNameAsc();
    }

    @Test
    void getCategoryBySlugThrowsNotFoundWhenAncestorIsInactive() {
        UUID inactiveRootId = UUID.randomUUID();
        UUID orphanId = UUID.randomUUID();
        Category orphan = category(orphanId, inactiveRootId, "Orphan", "orphan", 0, null, null, true);

        when(repository.findBySlugAndActiveTrue("orphan")).thenReturn(Optional.of(orphan));
        when(repository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc()).thenReturn(List.of(orphan));

        assertThatThrownBy(() -> service.getCategoryBySlug("orphan"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("category-not-found");
    }

    private static Category category(
            UUID id,
            UUID parentId,
            String name,
            String slug,
            int displayOrder,
            String seoTitle,
            String seoDescription,
            boolean active) {
        Category category = new Category();
        category.update(parentId, name, slug, displayOrder, seoTitle, seoDescription, active);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
