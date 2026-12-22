package org.opencommerce.storage;

import org.opencommerce.storage.dto.ImageUrls;
import org.opencommerce.storage.dto.StoredImage;

/**
 * Validates, re-encodes, and stores uploaded images as public {@link org.opencommerce.storage.dto.ImageVariant} JPEGs.
 */
public interface ImageUploadService {

    StoredImage upload(String folder, byte[] rawBytes, String originalFilename);

    void delete(String storageKey);

    ImageUrls urlsFor(String storageKey);
}
