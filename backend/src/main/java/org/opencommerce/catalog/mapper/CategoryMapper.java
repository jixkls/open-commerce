package org.opencommerce.catalog.mapper;

import java.util.LinkedHashMap;
import java.util.Map;
import org.mapstruct.Mapper;
import org.opencommerce.catalog.dto.AdminCategoryResponse;
import org.opencommerce.catalog.entity.Category;

@Mapper(componentModel = "spring")
public interface CategoryMapper {

    AdminCategoryResponse toResponse(Category category);

    default Map<String, Object> snapshot(Category category) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("name", category.getName());
        state.put("slug", category.getSlug());
        state.put("parentId", category.getParentId());
        state.put("displayOrder", category.getDisplayOrder());
        state.put("seoTitle", category.getSeoTitle());
        state.put("seoDescription", category.getSeoDescription());
        state.put("active", category.isActive());
        return state;
    }
}
