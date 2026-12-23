package org.opencommerce.identity;

import java.util.Map;
import java.util.UUID;

/**
 * Public API to record an admin write in the audit log, for any module. The author is the signed-in admin.
 * The entry is written synchronously and must join the caller's transaction, so the write and its audit
 * entry commit or roll back together; calling it outside a transaction fails.
 */
public interface AdminAuditLog {

    /**
     * Records one admin action.
     *
     * @param action     operation in UPPER_SNAKE_CASE, e.g. {@code UPDATE_PRODUCT}
     * @param entityType affected record type, e.g. {@code Product}
     * @param entityId   affected record id, or {@code null} when the action has no single record
     * @param before     state before the change ({@code null} on creation); never put secrets here
     * @param after      state after the change ({@code null} on removal); never put secrets here
     * @throws IllegalStateException when no admin is signed in
     */
    void record(String action, String entityType, UUID entityId, Map<String, ?> before, Map<String, ?> after);
}
