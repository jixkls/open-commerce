package org.opencommerce.shared.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FieldChangeTest {

    @Test
    void listsOnlyChangedFieldsInSnapshotOrder() {
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("name", "Ana");
        before.put("role", Role.OPERATOR);
        before.put("active", true);
        Map<String, Object> after = new LinkedHashMap<>(before);
        after.put("role", Role.ADMIN);
        after.put("active", false);

        assertThat(FieldChange.between(before, after)).containsExactly(
                new FieldChange("role", "OPERATOR", "ADMIN"),
                new FieldChange("active", "true", "false"));
    }

    @Test
    void creationAndRemovalUseNullOnTheMissingSide() {
        Map<String, Object> state = Map.of("name", "Ana");

        assertThat(FieldChange.between(Map.of(), state)).containsExactly(new FieldChange("name", null, "Ana"));
        assertThat(FieldChange.between(state, Map.of())).containsExactly(new FieldChange("name", "Ana", null));
    }

    @Test
    void nullValuesAreSupported() {
        Map<String, Object> before = new HashMap<>();
        before.put("description", null);

        assertThat(FieldChange.between(before, Map.of("description", "new")))
                .containsExactly(new FieldChange("description", null, "new"));
        assertThat(FieldChange.between(before, before)).isEmpty();
    }

    @Test
    void rendersDecimalsWithoutScientificNotation() {
        assertThat(FieldChange.between(Map.of("total", new BigDecimal("1E+7")), Map.of("total", new BigDecimal("19.90"))))
                .containsExactly(new FieldChange("total", "10000000", "19.90"));
    }

    private enum Role {
        OPERATOR,
        ADMIN
    }
}
