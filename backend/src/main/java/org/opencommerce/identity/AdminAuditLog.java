package org.opencommerce.identity;

import java.util.Map;
import java.util.UUID;

public interface AdminAuditLog {

    // before/after are stored as-is in an append-only table: never put secrets in them.
    void record(String action, String entityType, UUID entityId, Map<String, ?> before, Map<String, ?> after);
}
