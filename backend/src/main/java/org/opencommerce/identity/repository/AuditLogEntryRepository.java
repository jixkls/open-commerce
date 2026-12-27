package org.opencommerce.identity.repository;

import java.util.UUID;
import org.opencommerce.identity.entity.AuditLogEntry;
import org.springframework.data.repository.Repository;

public interface AuditLogEntryRepository extends Repository<AuditLogEntry, UUID> {

    AuditLogEntry save(AuditLogEntry entry);
}
