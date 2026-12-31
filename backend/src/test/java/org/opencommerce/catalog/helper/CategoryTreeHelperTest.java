package org.opencommerce.catalog.helper;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.opencommerce.catalog.dto.StoreCategoryBreadcrumbResponse;
import org.opencommerce.catalog.dto.StoreCategoryNodeResponse;
import org.opencommerce.catalog.entity.Category;
import org.springframework.test.util.ReflectionTestUtils;

class CategoryTreeHelperTest {

    @Test
    void buildsActiveTreePreservingOrderAndExcludingInactiveAndOrphans() {
        UUID clothesId = UUID.randomUUID();
        UUID shirtsId = UUID.randomUUID();
        UUID tshirtsId = UUID.randomUUID();
        UUID inactiveChildId = UUID.randomUUID();
        UUID inactiveRootId = UUID.randomUUID();
        UUID orphanChildId = UUID.randomUUID();
        UUID orphanGrandchildId = UUID.randomUUID();
        UUID accessoriesId = UUID.randomUUID();

        List<Category> categories = List.of(
                category(clothesId, null, "Clothes", "clothes", 0, true),
                category(accessoriesId, null, "Accessories", "accessories", 1, true),
                category(inactiveRootId, null, "Hidden", "hidden", 2, false),
                category(shirtsId, clothesId, "Shirts", "shirts", 0, true),
                category(inactiveChildId, clothesId, "Inactive Sub", "inactive-sub", 1, false),
                category(tshirtsId, shirtsId, "T-Shirts", "t-shirts", 0, true),
                category(orphanChildId, inactiveRootId, "Orphan", "orphan", 0, true),
                category(orphanGrandchildId, orphanChildId, "Orphan Leaf", "orphan-leaf", 0, true));

        List<StoreCategoryNodeResponse> tree = CategoryTreeHelper.buildActiveTree(categories);

        assertThat(tree).extracting(StoreCategoryNodeResponse::slug)
                .containsExactly("clothes", "accessories");
        assertThat(tree.get(0).children()).extracting(StoreCategoryNodeResponse::slug)
                .containsExactly("shirts");
        assertThat(tree.get(0).children().get(0).children()).extracting(StoreCategoryNodeResponse::slug)
                .containsExactly("t-shirts");
        assertThat(tree.get(1).children()).isEmpty();
    }

    @Test
    void buildsBreadcrumbsAndReturnsEmptyForInactiveMissingOrOrphan() {
        UUID rootId = UUID.randomUUID();
        UUID childId = UUID.randomUUID();
        UUID leafId = UUID.randomUUID();
        UUID inactiveRootId = UUID.randomUUID();
        UUID orphanId = UUID.randomUUID();

        List<Category> categories = List.of(
                category(rootId, null, "Clothes", "clothes", 0, true),
                category(childId, rootId, "Shirts", "shirts", 0, true),
                category(leafId, childId, "Long Sleeve", "long-sleeve", 0, true),
                category(inactiveRootId, null, "Old", "old", 1, false),
                category(orphanId, inactiveRootId, "Orphan", "orphan", 0, true));

        assertThat(CategoryTreeHelper.buildBreadcrumbs(leafId, categories))
                .extracting(StoreCategoryBreadcrumbResponse::slug)
                .containsExactly("clothes", "shirts", "long-sleeve");
        assertThat(CategoryTreeHelper.buildBreadcrumbs(rootId, categories))
                .extracting(StoreCategoryBreadcrumbResponse::slug)
                .containsExactly("clothes");
        assertThat(CategoryTreeHelper.buildBreadcrumbs(inactiveRootId, categories)).isEmpty();
        assertThat(CategoryTreeHelper.buildBreadcrumbs(orphanId, categories)).isEmpty();
        assertThat(CategoryTreeHelper.buildBreadcrumbs(UUID.randomUUID(), categories)).isEmpty();
    }

    @Test
    void collectsActiveDescendantIdsAndReturnsEmptyForInactiveOrOrphan() {
        UUID rootId = UUID.randomUUID();
        UUID shirtsId = UUID.randomUUID();
        UUID tshirtsId = UUID.randomUUID();
        UUID inactiveChildId = UUID.randomUUID();
        UUID inactiveRootId = UUID.randomUUID();
        UUID orphanId = UUID.randomUUID();

        List<Category> categories = List.of(
                category(rootId, null, "Clothes", "clothes", 0, true),
                category(shirtsId, rootId, "Shirts", "shirts", 0, true),
                category(tshirtsId, shirtsId, "T-Shirts", "t-shirts", 0, true),
                category(inactiveChildId, rootId, "Hidden", "hidden", 1, false),
                category(inactiveRootId, null, "Old", "old", 2, false),
                category(orphanId, inactiveRootId, "Orphan", "orphan", 0, true));

        assertThat(CategoryTreeHelper.collectActiveDescendantIds(rootId, categories))
                .containsExactly(rootId, shirtsId, tshirtsId);
        assertThat(CategoryTreeHelper.collectActiveDescendantIds(tshirtsId, categories))
                .containsExactly(tshirtsId);
        assertThat(CategoryTreeHelper.collectActiveDescendantIds(inactiveChildId, categories)).isEmpty();
        assertThat(CategoryTreeHelper.collectActiveDescendantIds(orphanId, categories)).isEmpty();
        assertThat(CategoryTreeHelper.collectActiveDescendantIds(UUID.randomUUID(), categories)).isEmpty();
    }

    @Test
    void buildsActiveChildrenAndGuardsAgainstCycles() {
        UUID aId = UUID.randomUUID();
        UUID bId = UUID.randomUUID();
        UUID rootId = UUID.randomUUID();
        UUID childId = UUID.randomUUID();

        List<Category> categories = List.of(
                category(aId, bId, "Cycle A", "cycle-a", 0, true),
                category(bId, aId, "Cycle B", "cycle-b", 1, true),
                category(rootId, null, "Root", "root", 2, true),
                category(childId, rootId, "Child", "child", 0, true));

        assertThat(CategoryTreeHelper.buildActiveTree(categories))
                .extracting(StoreCategoryNodeResponse::slug)
                .containsExactly("root");
        assertThat(CategoryTreeHelper.buildActiveChildren(rootId, categories))
                .extracting(StoreCategoryNodeResponse::slug)
                .containsExactly("child");
        assertThat(CategoryTreeHelper.buildActiveChildren(aId, categories)).isEmpty();
        assertThat(CategoryTreeHelper.buildBreadcrumbs(aId, categories)).isEmpty();
        assertThat(CategoryTreeHelper.collectActiveDescendantIds(aId, categories)).isEmpty();
    }

    @Test
    void collectsActiveReachableIdsExcludingInactiveOrphansAndCycles() {
        UUID rootId = UUID.randomUUID();
        UUID childId = UUID.randomUUID();
        UUID inactiveRootId = UUID.randomUUID();
        UUID orphanId = UUID.randomUUID();
        UUID cycleA = UUID.randomUUID();
        UUID cycleB = UUID.randomUUID();

        List<Category> categories = List.of(
                category(rootId, null, "Root", "root", 0, true),
                category(childId, rootId, "Child", "child", 0, true),
                category(inactiveRootId, null, "Inactive", "inactive", 1, false),
                category(orphanId, inactiveRootId, "Orphan", "orphan", 0, true),
                category(cycleA, cycleB, "Cycle A", "cycle-a", 2, true),
                category(cycleB, cycleA, "Cycle B", "cycle-b", 3, true));

        assertThat(CategoryTreeHelper.collectActiveReachableIds(categories))
                .containsExactly(rootId, childId);
    }

    private static Category category(
            UUID id, UUID parentId, String name, String slug, int displayOrder, boolean active) {
        Category category = new Category();
        category.update(parentId, name, slug, displayOrder, null, null, active);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
