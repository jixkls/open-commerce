package org.opencommerce.notification.repository;

import java.util.Optional;
import java.util.UUID;
import org.opencommerce.notification.entity.EmailLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailLogRepository extends JpaRepository<EmailLog, UUID>, EmailLogRepositoryCustom {

    Optional<EmailLog> findByIdempotencyKey(String idempotencyKey);

    Optional<EmailLog> findByProviderId(String providerId);

    long countByIdempotencyKeyStartingWith(String idempotencyKeyPrefix);
}
