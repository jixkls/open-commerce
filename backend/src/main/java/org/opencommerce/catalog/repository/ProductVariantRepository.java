package org.opencommerce.catalog.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.opencommerce.catalog.entity.ProductVariant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, UUID> {

    List<ProductVariant> findAllByProductIdOrderByCreatedAtAscIdAsc(UUID productId);

    List<ProductVariant> findAllByProductIdInOrderByCreatedAtAscIdAsc(Collection<UUID> productIds);

    Optional<ProductVariant> findByIdAndProductId(UUID id, UUID productId);
}
