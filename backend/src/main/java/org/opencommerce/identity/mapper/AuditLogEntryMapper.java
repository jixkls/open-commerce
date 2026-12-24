package org.opencommerce.identity.mapper;

import java.util.Map;
import org.opencommerce.identity.dto.AuditLogEntryResponse;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.entity.AuditLogEntry;
import org.opencommerce.shared.persistence.FieldChange;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.json.JsonMapper;

@Component
public class AuditLogEntryMapper {

    private static final TypeReference<Map<String, Object>> STATE = new TypeReference<>() {
    };

    private final ObjectWriter stateWriter;
    private final ObjectReader stateReader;

    public AuditLogEntryMapper(JsonMapper jsonMapper) {
        this.stateWriter = jsonMapper.writer().with(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN);
        this.stateReader = jsonMapper.readerFor(STATE).with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    }

    public String toJson(Map<String, ?> state) {
        return state == null ? null : stateWriter.writeValueAsString(state);
    }

    public AuditLogEntryResponse toResponse(AuditLogEntry entry) {
        AdminUser author = entry.getAdminUser();
        return new AuditLogEntryResponse(entry.getId(), entry.getOccurredAt(), entry.getAction(),
                entry.getEntityType(), entry.getEntityId(), author.getId(), author.getName(), author.getEmail(),
                FieldChange.between(fromJson(entry.getBeforeState()), fromJson(entry.getAfterState())));
    }

    private Map<String, Object> fromJson(String json) {
        return json == null ? Map.of() : stateReader.readValue(json);
    }
}
