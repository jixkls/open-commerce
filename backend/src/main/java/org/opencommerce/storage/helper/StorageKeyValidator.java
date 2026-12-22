package org.opencommerce.storage.helper;

import java.util.regex.Pattern;

public final class StorageKeyValidator {

    private static final Pattern SAFE_KEY = Pattern.compile("^[a-zA-Z0-9][a-zA-Z0-9/_.-]*$");

    private StorageKeyValidator() {
    }

    public static String validateKey(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Storage key must not be blank");
        }
        if (key.startsWith("/") || key.contains("\\") || key.indexOf('\0') >= 0
                || key.contains("..") || key.contains("//") || !SAFE_KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Invalid storage key: " + key);
        }
        return key;
    }

    public static String validateFolder(String folder) {
        validateKey(folder);
        if (folder.endsWith("/")) {
            throw new IllegalArgumentException("Storage folder must not end with '/': " + folder);
        }
        return folder;
    }

    public static String normalizeBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException("Storage public base URL must not be blank");
        }
        String normalized = baseUrl.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}
