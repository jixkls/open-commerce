package org.opencommerce.catalog.repository;

import java.util.UUID;
import org.opencommerce.catalog.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, UUID>, ProductQueryRepository {
}
