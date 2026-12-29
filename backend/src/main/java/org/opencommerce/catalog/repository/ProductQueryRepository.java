package org.opencommerce.catalog.repository;

import java.util.List;
import java.util.UUID;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductStatus;

public interface ProductQueryRepository {

    ProductPageSlice findFiltered(String search, ProductStatus status, UUID categoryId, int page, int size);

    record ProductPageSlice(List<Product> items, long totalItems) {
    }
}
