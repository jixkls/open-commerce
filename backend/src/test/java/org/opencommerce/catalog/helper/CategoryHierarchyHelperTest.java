package org.opencommerce.catalog.helper;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.opencommerce.catalog.entity.Category;
import org.springframework.test.util.ReflectionTestUtils;

class CategoryHierarchyHelperTest {

    @Test
    void subtreeIdsCollectsRootAndAllDescendantsExcludingSiblings() {
        UUID rootId = UUID.randomUUID();
        UUID childId = UUID.randomUUID();
        UUID grandchildId = UUID.randomUUID();
        UUID siblingId = UUID.randomUUID();
        UUID siblingChildId = UUID.randomUUID();

        List<Category> categories = List.of(
                category(rootId, null, true),
                category(childId, rootId, true),
                category(grandchildId, childId, false),
                category(siblingId, null, true),
                category(siblingChildId, siblingId, true));

        assertThat(CategoryHierarchyHelper.subtreeIds(rootId, categories))
                .containsExactlyInAnyOrder(rootId, childId, grandchildId);
        assertThat(CategoryHierarchyHelper.subtreeIds(grandchildId, categories))
                .containsExactly(grandchildId);
    }

    @Test
    void subtreeIdsTerminatesOnCycles() {
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        List<Category> categories = List.of(
                category(firstId, secondId, true),
                category(secondId, firstId, true));

        assertThat(CategoryHierarchyHelper.subtreeIds(firstId, categories))
                .containsExactlyInAnyOrder(firstId, secondId);
    }

    @Test
    void isActiveInHierarchyChecksSelfAncestorsMissingAndCycles() {
        UUID rootId = UUID.randomUUID();
        UUID midId = UUID.randomUUID();
        UUID leafId = UUID.randomUUID();
        UUID inactiveRootId = UUID.randomUUID();
        UUID underInactiveRootId = UUID.randomUUID();
        UUID underInactiveMidId = UUID.randomUUID();
        UUID cycleA = UUID.randomUUID();
        UUID cycleB = UUID.randomUUID();

        List<Category> categories = List.of(
                category(rootId, null, true),
                category(midId, rootId, true),
                category(leafId, midId, true),
                category(inactiveRootId, null, false),
                category(underInactiveRootId, inactiveRootId, true),
                category(underInactiveMidId, underInactiveRootId, true),
                category(cycleA, cycleB, true),
                category(cycleB, cycleA, true));

        assertThat(CategoryHierarchyHelper.isActiveInHierarchy(rootId, categories)).isTrue();
        assertThat(CategoryHierarchyHelper.isActiveInHierarchy(leafId, categories)).isTrue();
        assertThat(CategoryHierarchyHelper.isActiveInHierarchy(inactiveRootId, categories)).isFalse();
        assertThat(CategoryHierarchyHelper.isActiveInHierarchy(underInactiveRootId, categories)).isFalse();
        assertThat(CategoryHierarchyHelper.isActiveInHierarchy(underInactiveMidId, categories)).isFalse();
        assertThat(CategoryHierarchyHelper.isActiveInHierarchy(UUID.randomUUID(), categories)).isFalse();
        assertThat(CategoryHierarchyHelper.isActiveInHierarchy(cycleA, categories)).isFalse();
    }

    private static Category category(UUID id, UUID parentId, boolean active) {
        Category category = new Category();
        category.update(parentId, "cat", "cat", 0, null, null, active);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
