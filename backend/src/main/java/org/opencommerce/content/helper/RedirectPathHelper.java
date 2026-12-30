package org.opencommerce.content.helper;

import java.net.URI;
import java.util.Arrays;
import org.opencommerce.shared.error.BusinessException;

/**
 * Pure validation and normalization for internal 301 redirect paths.
 */
public final class RedirectPathHelper {

    public static final int MAX_PATH_LENGTH = 2048;
    private static final String ERROR_CODE = "invalid-redirect-path";

    private RedirectPathHelper() {
    }

    public static String normalizeSourcePath(String raw) {
        return validateAndNormalize(raw, false);
    }

    public static String normalizeTargetPath(String raw) {
        return validateAndNormalize(raw, true);
    }

    public static String extractPathname(String normalizedPath) {
        int queryIndex = normalizedPath.indexOf('?');
        return queryIndex >= 0 ? normalizedPath.substring(0, queryIndex) : normalizedPath;
    }

    private static String validateAndNormalize(String raw, boolean allowQuery) {
        if (raw == null) {
            throw new BusinessException(ERROR_CODE, "Path must not be empty");
        }

        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new BusinessException(ERROR_CODE, "Path must not be empty");
        }
        if (trimmed.length() > MAX_PATH_LENGTH) {
            throw new BusinessException(ERROR_CODE, "Path must not exceed " + MAX_PATH_LENGTH + " characters");
        }

        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch <= 0x1F || ch == 0x7F || Character.isWhitespace(ch)) {
                throw new BusinessException(ERROR_CODE, "Path must not contain whitespace or control characters");
            }
            if (ch == '\\') {
                throw new BusinessException(ERROR_CODE, "Path must not contain backslashes");
            }
            if (ch == '#') {
                throw new BusinessException(ERROR_CODE, "Path must not contain fragments");
            }
        }

        int queryIndex = trimmed.indexOf('?');
        if (!allowQuery && queryIndex >= 0) {
            throw new BusinessException(ERROR_CODE, "Source path must not contain a query string");
        }

        String pathname = queryIndex >= 0 ? trimmed.substring(0, queryIndex) : trimmed;
        String query = queryIndex >= 0 ? trimmed.substring(queryIndex) : "";

        if (!pathname.startsWith("/") || pathname.startsWith("//") || pathname.contains("//")) {
            throw new BusinessException(ERROR_CODE, "Path must be an internal path starting with a single '/'");
        }

        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ERROR_CODE, "Path is not a valid internal URL path");
        }

        if (uri.getScheme() != null || uri.getRawAuthority() != null || uri.getHost() != null
                || uri.getRawFragment() != null) {
            throw new BusinessException(ERROR_CODE, "Path must be an internal path without scheme or host");
        }

        boolean hasDotSegment = Arrays.stream(pathname.split("/"))
                .anyMatch(segment -> segment.equals(".") || segment.equals(".."));
        if (hasDotSegment) {
            throw new BusinessException(ERROR_CODE, "Path must not contain dot segments");
        }

        String normalizedPathname = pathname.length() > 1 && pathname.endsWith("/")
                ? pathname.substring(0, pathname.length() - 1)
                : pathname;

        return normalizedPathname + query;
    }
}
