package org.opencommerce.catalog.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface ProductRepository extends JpaRepository<Product, UUID>, ProductQueryRepository {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Product> findForUpdateById(UUID id);

    Optional<Product> findBySlugAndStatus(String slug, ProductStatus status);
}
