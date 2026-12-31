package org.opencommerce.catalog.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.opencommerce.catalog.dto.StoreProductSort;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductStatus;

public interface ProductQueryRepository {

    ProductPageSlice findFiltered(String search, ProductStatus status, UUID categoryId, int page, int size);

    ProductPageSlice findPublicCatalog(PublicCatalogFilter filter, int page, int size);

    boolean existsByStatusAndCategoryIdIn(ProductStatus status, Collection<UUID> categoryIds);

    record PublicCatalogFilter(
            Set<UUID> reachableCategoryIds,
            Set<UUID> categoryFilterIds,
            String search,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            StoreProductSort sort) {
    }

    record ProductPageSlice(List<Product> items, long totalItems) {
    }
}
