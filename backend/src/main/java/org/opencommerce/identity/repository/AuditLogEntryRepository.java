package org.opencommerce.identity.repository;

import java.util.UUID;
import org.opencommerce.identity.entity.AuditLogEntry;
import org.springframework.data.repository.Repository;

/** Insert-only on purpose: no update or delete methods are exposed. Searches live in {@link AuditLogQueries}. */
public interface AuditLogEntryRepository extends Repository<AuditLogEntry, UUID> {

    AuditLogEntry save(AuditLogEntry entry);
}
