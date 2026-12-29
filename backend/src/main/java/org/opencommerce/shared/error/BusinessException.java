package org.opencommerce.shared.error;

import java.util.Map;

public class BusinessException extends RuntimeException {

    private final String code;
    private final Map<String, Object> properties;

    public BusinessException(String code, String message) {
        this(code, message, Map.of());
    }

    public BusinessException(String code, String message, Map<String, Object> properties) {
        super(message);
        this.code = code;
        this.properties = Map.copyOf(properties);
    }

    public String getCode() {
        return code;
    }

    public Map<String, Object> getProperties() {
        return properties;
    }
}
