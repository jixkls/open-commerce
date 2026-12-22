package org.opencommerce.storage;

/**
 * Low-level object storage port for publicly served assets (local disk in dev, S3/R2 in production).
 */
public interface StorageService {

    void storePublic(String key, byte[] content, String contentType);

    void deletePublic(String key);

    boolean existsPublic(String key);

    String publicUrl(String key);
}
