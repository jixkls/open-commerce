package org.opencommerce.storage.dto;

/**
 * Result of uploading and processing an image across all variants.
 */
public record StoredImage(String storageKey, ImageUrls urls) {
}
