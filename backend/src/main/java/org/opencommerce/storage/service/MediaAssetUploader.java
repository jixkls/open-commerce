package org.opencommerce.storage.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.opencommerce.storage.ObjectStorage;
import org.opencommerce.storage.helper.StorageKeyValidator;
import org.springframework.stereotype.Component;

/**
 * Shared uploader that persists a set of {@link ProcessedAsset} outputs atomically
 * (with best-effort rollback) and deletes them by base storage key.
 */
@Component
class MediaAssetUploader {

    private final ObjectStorage objectStorage;

    MediaAssetUploader(ObjectStorage objectStorage) {
        this.objectStorage = objectStorage;
    }

    String storeAll(String folder, List<ProcessedAsset> assets) {
        String validFolder = StorageKeyValidator.validateFolder(folder);
        if (assets == null || assets.isEmpty()) {
            throw new IllegalArgumentException("At least one processed asset is required");
        }

        String baseKey = validFolder + "/" + UUID.randomUUID();
        List<String> storedKeys = new ArrayList<>(assets.size());
        try {
            for (ProcessedAsset asset : assets) {
                String assetKey = baseKey + asset.keySuffix();
                objectStorage.storePublic(assetKey, asset.content(), asset.contentType());
                storedKeys.add(assetKey);
            }
        } catch (RuntimeException ex) {
            rollbackStored(storedKeys, ex);
            throw ex;
        }
        return baseKey;
    }

    void deleteAll(String storageKey, List<String> keySuffixes) {
        String validKey = StorageKeyValidator.validateKey(storageKey);
        for (String suffix : keySuffixes) {
            objectStorage.deletePublic(validKey + suffix);
        }
    }

    private void rollbackStored(List<String> storedKeys, RuntimeException original) {
        for (String key : storedKeys) {
            try {
                objectStorage.deletePublic(key);
            } catch (RuntimeException cleanupEx) {
                original.addSuppressed(cleanupEx);
            }
        }
    }
}
