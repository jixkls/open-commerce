package org.opencommerce.identity.mapper;

import java.util.Map;
import org.opencommerce.identity.dto.AuditLogEntryResponse;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.entity.AuditLogEntry;
import org.opencommerce.shared.persistence.FieldChange;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Hand-written (not MapStruct) because the stored before/after JSON becomes a list of changed fields. */
@Component
public class AuditLogEntryMapper {

    private static final TypeReference<Map<String, Object>> STATE = new TypeReference<>() {
    };

    private final JsonMapper jsonMapper;

    public AuditLogEntryMapper(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public String toJson(Map<String, ?> state) {
        return state == null ? null : jsonMapper.writeValueAsString(state);
    }

    public AuditLogEntryResponse toResponse(AuditLogEntry entry) {
        AdminUser author = entry.getAdminUser();
        return new AuditLogEntryResponse(entry.getId(), entry.getOccurredAt(), entry.getAction(),
                entry.getEntityType(), entry.getEntityId(), author.getId(), author.getName(), author.getEmail(),
                FieldChange.between(fromJson(entry.getBeforeState()), fromJson(entry.getAfterState())));
    }

    private Map<String, Object> fromJson(String json) {
        return json == null ? Map.of() : jsonMapper.readValue(json, STATE);
    }
}
