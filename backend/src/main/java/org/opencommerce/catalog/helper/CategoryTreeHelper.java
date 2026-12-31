package org.opencommerce.catalog.helper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.opencommerce.catalog.dto.StoreCategoryBreadcrumbResponse;
import org.opencommerce.catalog.dto.StoreCategoryNodeResponse;
import org.opencommerce.catalog.entity.Category;

public final class CategoryTreeHelper {

    private CategoryTreeHelper() {
    }

    public static List<StoreCategoryNodeResponse> buildActiveTree(List<Category> categories) {
        Map<UUID, Category> activeById = indexActive(categories);
        Map<UUID, List<Category>> childrenByParent = groupByParent(activeById);
        List<Category> roots = childrenByParent.getOrDefault(null, List.of());

        List<StoreCategoryNodeResponse> tree = new ArrayList<>(roots.size());
        Set<UUID> visiting = new HashSet<>();
        for (Category root : roots) {
            tree.add(toNode(root, childrenByParent, visiting));
        }
        return tree;
    }

    public static List<StoreCategoryNodeResponse> buildActiveChildren(UUID parentId, List<Category> categories) {
        Map<UUID, Category> activeById = indexActive(categories);
        if (!isReachableFromActiveRoot(parentId, activeById)) {
            return List.of();
        }
        Map<UUID, List<Category>> childrenByParent = groupByParent(activeById);
        List<Category> directChildren = childrenByParent.getOrDefault(parentId, List.of());

        List<StoreCategoryNodeResponse> nodes = new ArrayList<>(directChildren.size());
        Set<UUID> visiting = new HashSet<>();
        visiting.add(parentId);
        for (Category child : directChildren) {
            if (!visiting.contains(child.getId())) {
                nodes.add(toNode(child, childrenByParent, visiting));
            }
        }
        return nodes;
    }

    public static List<StoreCategoryBreadcrumbResponse> buildBreadcrumbs(UUID categoryId, List<Category> categories) {
        Map<UUID, Category> activeById = indexActive(categories);
        List<StoreCategoryBreadcrumbResponse> path = new ArrayList<>();
        Set<UUID> visited = new HashSet<>();

        UUID currentId = categoryId;
        while (currentId != null) {
            if (!visited.add(currentId)) {
                return List.of();
            }
            Category current = activeById.get(currentId);
            if (current == null) {
                return List.of();
            }
            path.add(new StoreCategoryBreadcrumbResponse(current.getId(), current.getName(), current.getSlug()));
            currentId = current.getParentId();
        }

        Collections.reverse(path);
        return path;
    }

    public static Set<UUID> collectActiveDescendantIds(UUID categoryId, List<Category> categories) {
        Map<UUID, Category> activeById = indexActive(categories);
        if (!isReachableFromActiveRoot(categoryId, activeById)) {
            return Set.of();
        }
        Map<UUID, List<Category>> childrenByParent = groupByParent(activeById);

        Set<UUID> collected = new LinkedHashSet<>();
        Deque<UUID> stack = new ArrayDeque<>();
        stack.push(categoryId);
        while (!stack.isEmpty()) {
            UUID currentId = stack.pop();
            if (!collected.add(currentId)) {
                continue;
            }
            List<Category> children = childrenByParent.getOrDefault(currentId, List.of());
            for (int i = children.size() - 1; i >= 0; i--) {
                UUID childId = children.get(i).getId();
                if (!collected.contains(childId)) {
                    stack.push(childId);
                }
            }
        }
        return collected;
    }

    public static Set<UUID> collectActiveReachableIds(List<Category> categories) {
        Map<UUID, Category> activeById = indexActive(categories);
        Set<UUID> reachable = new LinkedHashSet<>();
        for (UUID categoryId : activeById.keySet()) {
            if (isReachableFromActiveRoot(categoryId, activeById)) {
                reachable.add(categoryId);
            }
        }
        return reachable;
    }

    private static Map<UUID, Category> indexActive(List<Category> categories) {
        Map<UUID, Category> activeById = new LinkedHashMap<>();
        for (Category category : categories) {
            if (category.isActive()) {
                activeById.put(category.getId(), category);
            }
        }
        return activeById;
    }

    private static Map<UUID, List<Category>> groupByParent(Map<UUID, Category> activeById) {
        Map<UUID, List<Category>> childrenByParent = new LinkedHashMap<>();
        for (Category category : activeById.values()) {
            childrenByParent.computeIfAbsent(category.getParentId(), ignored -> new ArrayList<>()).add(category);
        }
        return childrenByParent;
    }

    private static boolean isReachableFromActiveRoot(UUID categoryId, Map<UUID, Category> activeById) {
        if (categoryId == null) {
            return false;
        }
        Set<UUID> visited = new HashSet<>();
        UUID currentId = categoryId;
        while (currentId != null) {
            if (!visited.add(currentId)) {
                return false;
            }
            Category current = activeById.get(currentId);
            if (current == null) {
                return false;
            }
            currentId = current.getParentId();
        }
        return true;
    }

    private static StoreCategoryNodeResponse toNode(
            Category category,
            Map<UUID, List<Category>> childrenByParent,
            Set<UUID> visiting) {
        visiting.add(category.getId());
        try {
            List<Category> directChildren = childrenByParent.getOrDefault(category.getId(), List.of());
            List<StoreCategoryNodeResponse> childNodes = new ArrayList<>(directChildren.size());
            for (Category child : directChildren) {
                if (!visiting.contains(child.getId())) {
                    childNodes.add(toNode(child, childrenByParent, visiting));
                }
            }
            return new StoreCategoryNodeResponse(
                    category.getId(),
                    category.getName(),
                    category.getSlug(),
                    category.getSeoTitle(),
                    category.getSeoDescription(),
                    childNodes);
        } finally {
            visiting.remove(category.getId());
        }
    }
}
