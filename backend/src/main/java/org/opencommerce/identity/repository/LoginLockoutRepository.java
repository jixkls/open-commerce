package org.opencommerce.identity.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.opencommerce.identity.LockoutScope;
import org.opencommerce.identity.entity.LoginLockout;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface LoginLockoutRepository extends JpaRepository<LoginLockout, UUID>, LoginLockoutPurgeRepository {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LoginLockout> findByScopeTypeAndScopeKey(LockoutScope scopeType, String scopeKey);
}
