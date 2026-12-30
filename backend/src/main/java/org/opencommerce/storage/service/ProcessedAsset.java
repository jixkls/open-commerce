package org.opencommerce.storage.service;

import java.util.Objects;

/**
 * Single processed media output ready to be stored under {@code baseKey + keySuffix}.
 */
record ProcessedAsset(String keySuffix, byte[] content, String contentType) {

    ProcessedAsset {
        if (keySuffix == null || keySuffix.isBlank()) {
            throw new IllegalArgumentException("Asset key suffix must not be blank");
        }
        Objects.requireNonNull(content, "Asset content must not be null");
        if (contentType == null || contentType.isBlank()) {
            throw new IllegalArgumentException("Asset content type must not be blank");
        }
    }
}
