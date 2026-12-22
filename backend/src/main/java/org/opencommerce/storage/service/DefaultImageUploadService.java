package org.opencommerce.storage.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.opencommerce.storage.ImageUploadService;
import org.opencommerce.storage.StorageService;
import org.opencommerce.storage.dto.ImageUrls;
import org.opencommerce.storage.dto.ImageVariant;
import org.opencommerce.storage.dto.StoredImage;
import org.opencommerce.storage.helper.StorageKeyValidator;
import org.springframework.stereotype.Service;

@Service
class DefaultImageUploadService implements ImageUploadService {

    private static final String JPEG_CONTENT_TYPE = "image/jpeg";

    private final ImageProcessor imageProcessor;
    private final StorageService storageService;

    DefaultImageUploadService(ImageProcessor imageProcessor, StorageService storageService) {
        this.imageProcessor = imageProcessor;
        this.storageService = storageService;
    }

    @Override
    public StoredImage upload(String folder, byte[] rawBytes, String originalFilename) {
        String validFolder = StorageKeyValidator.validateFolder(folder);
        Map<ImageVariant, byte[]> variants = imageProcessor.process(rawBytes, originalFilename);
        String baseKey = validFolder + "/" + UUID.randomUUID();

        List<String> storedKeys = new ArrayList<>(variants.size());
        try {
            for (ImageVariant variant : ImageVariant.values()) {
                String variantKey = variant.keyFor(baseKey);
                storageService.storePublic(variantKey, variants.get(variant), JPEG_CONTENT_TYPE);
                storedKeys.add(variantKey);
            }
        } catch (RuntimeException ex) {
            rollbackStored(storedKeys, ex);
            throw ex;
        }

        return new StoredImage(baseKey, urlsFor(baseKey));
    }

    @Override
    public void delete(String storageKey) {
        String validKey = StorageKeyValidator.validateKey(storageKey);
        for (ImageVariant variant : ImageVariant.values()) {
            storageService.deletePublic(variant.keyFor(validKey));
        }
    }

    @Override
    public ImageUrls urlsFor(String storageKey) {
        String validKey = StorageKeyValidator.validateKey(storageKey);
        return new ImageUrls(
                storageService.publicUrl(ImageVariant.THUMB.keyFor(validKey)),
                storageService.publicUrl(ImageVariant.CARD.keyFor(validKey)),
                storageService.publicUrl(ImageVariant.ZOOM.keyFor(validKey)));
    }

    private void rollbackStored(List<String> storedKeys, RuntimeException original) {
        for (String key : storedKeys) {
            try {
                storageService.deletePublic(key);
            } catch (RuntimeException cleanupEx) {
                original.addSuppressed(cleanupEx);
            }
        }
    }
}
