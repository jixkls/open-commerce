package org.opencommerce.identity.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.entity.AuditLogEntry;
import org.opencommerce.shared.persistence.FieldChange;
import tools.jackson.databind.json.JsonMapper;

class AuditLogEntryMapperTest {

    private final AuditLogEntryMapper mapper = new AuditLogEntryMapper(JsonMapper.builder().build());

    @Test
    void decimalsKeepTheirScaleAndPlainFormatThroughTheRoundTrip() {
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("price", new BigDecimal("19.90"));
        before.put("total", new BigDecimal("12345678.90"));
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("price", new BigDecimal("20.00"));
        after.put("total", new BigDecimal("1E+7"));

        String afterJson = mapper.toJson(after);
        assertThat(afterJson).isEqualTo("{\"price\":20.00,\"total\":10000000}");

        AuditLogEntry entry = new AuditLogEntry(new AdminUser("Ana", "ana@example.com", "hash", AdminRole.ADMIN),
                "UPDATE_PRODUCT", "Product", UUID.randomUUID(), mapper.toJson(before), afterJson);

        assertThat(mapper.toResponse(entry).changes()).containsExactly(
                new FieldChange("price", "19.90", "20.00"),
                new FieldChange("total", "12345678.90", "10000000"));
    }
}
