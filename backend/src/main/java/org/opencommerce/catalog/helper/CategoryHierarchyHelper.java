package org.opencommerce.catalog.helper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.error.NotFoundException;

public final class CategoryHierarchyHelper {

    private CategoryHierarchyHelper() {
    }

    public static void validateMove(UUID id, UUID parentId, List<Category> categories) {
        Map<UUID, UUID> parents = new HashMap<>();
        for (Category category : categories) {
            parents.put(category.getId(), category.getParentId());
        }
        if (!parents.containsKey(parentId)) {
            throw new NotFoundException("category-not-found", "Category not found");
        }
        for (UUID ancestor = parentId; ancestor != null; ancestor = parents.get(ancestor)) {
            if (id.equals(ancestor)) {
                throw new BusinessException("category-cycle", "A category cannot be its own ancestor");
            }
        }
    }

    public static Set<UUID> subtreeIds(UUID rootId, List<Category> categories) {
        Map<UUID, List<UUID>> childrenByParent = new HashMap<>();
        for (Category category : categories) {
            UUID parentId = category.getParentId();
            if (parentId != null) {
                childrenByParent.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(category.getId());
            }
        }

        Set<UUID> subtree = new HashSet<>();
        Deque<UUID> queue = new ArrayDeque<>();
        subtree.add(rootId);
        queue.add(rootId);
        while (!queue.isEmpty()) {
            UUID current = queue.poll();
            for (UUID childId : childrenByParent.getOrDefault(current, List.of())) {
                if (subtree.add(childId)) {
                    queue.add(childId);
                }
            }
        }
        return Set.copyOf(subtree);
    }

    public static boolean isActiveInHierarchy(UUID categoryId, List<Category> categories) {
        Map<UUID, Category> byId = new HashMap<>();
        for (Category category : categories) {
            byId.put(category.getId(), category);
        }

        Set<UUID> visited = new HashSet<>();
        UUID currentId = categoryId;
        while (currentId != null) {
            if (!visited.add(currentId)) {
                return false;
            }
            Category current = byId.get(currentId);
            if (current == null || !current.isActive()) {
                return false;
            }
            currentId = current.getParentId();
        }
        return true;
    }
}
