package org.opencommerce.shared.persistence;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** One field whose value changed, with both values rendered as text ({@code null} when absent). */
public record FieldChange(
        @Schema(requiredMode = RequiredMode.REQUIRED) String field,
        @Schema(types = {"string", "null"}) String before,
        @Schema(types = {"string", "null"}) String after) {

    /** Compares two snapshots and returns the changed fields, in the order the snapshots list them. */
    public static List<FieldChange> between(Map<String, ?> before, Map<String, ?> after) {
        Set<String> fields = new LinkedHashSet<>(after.keySet());
        fields.addAll(before.keySet());
        List<FieldChange> changes = new ArrayList<>();
        for (String field : fields) {
            Object previous = before.get(field);
            Object current = after.get(field);
            if (!Objects.equals(previous, current)) {
                changes.add(new FieldChange(field, render(previous), render(current)));
            }
        }
        return List.copyOf(changes);
    }

    private static String render(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
