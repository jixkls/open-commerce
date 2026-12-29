package org.opencommerce.catalog.helper;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import org.opencommerce.shared.error.BusinessException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public final class VariantOptionsHelper {

    private static final int MAX_OPTIONS = 20;
    private static final int MAX_ENTRY_LENGTH = 100;
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<TreeMap<String, String>> MAP_TYPE = new TypeReference<>() {
    };

    private VariantOptionsHelper() {
    }

    public static String toCanonicalJson(Map<String, String> optionValues) {
        if (optionValues == null || optionValues.isEmpty()) {
            return "{}";
        }
        if (optionValues.size() > MAX_OPTIONS) {
            throw new BusinessException(
                    "invalid-variant-options",
                    "Variant cannot have more than " + MAX_OPTIONS + " options");
        }
        TreeMap<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, String> entry : optionValues.entrySet()) {
            String key = normalizeEntry(entry.getKey(), "Option name");
            String value = normalizeEntry(entry.getValue(), "Option value");
            if (sorted.putIfAbsent(key, value) != null) {
                throw new BusinessException(
                        "invalid-variant-options",
                        "Duplicate option name: " + key);
            }
        }
        return JSON_MAPPER.writeValueAsString(sorted);
    }

    public static Map<String, String> fromJson(String optionValuesJson) {
        if (optionValuesJson == null || optionValuesJson.isBlank()) {
            return Map.of();
        }
        TreeMap<String, String> parsed = JSON_MAPPER.readValue(optionValuesJson, MAP_TYPE);
        return Collections.unmodifiableMap(new LinkedHashMap<>(parsed));
    }

    private static String normalizeEntry(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException("invalid-variant-options", label + " must not be blank");
        }
        String stripped = raw.strip();
        if (stripped.length() > MAX_ENTRY_LENGTH) {
            throw new BusinessException(
                    "invalid-variant-options",
                    label + " must have at most " + MAX_ENTRY_LENGTH + " characters");
        }
        return stripped;
    }
}
