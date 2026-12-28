package org.opencommerce.catalog.helper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
}
