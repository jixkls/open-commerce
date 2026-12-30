package org.opencommerce.identity.repository;

import java.time.Instant;

public interface LoginLockoutPurgeRepository {

    long deleteUpdatedBefore(Instant threshold);
}
