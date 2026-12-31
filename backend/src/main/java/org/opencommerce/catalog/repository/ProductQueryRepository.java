package org.opencommerce.catalog.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductStatus;

public interface ProductQueryRepository {

    ProductPageSlice findFiltered(String search, ProductStatus status, UUID categoryId, int page, int size);

    boolean existsByStatusAndCategoryIdIn(ProductStatus status, Collection<UUID> categoryIds);

    record ProductPageSlice(List<Product> items, long totalItems) {
    }
}
