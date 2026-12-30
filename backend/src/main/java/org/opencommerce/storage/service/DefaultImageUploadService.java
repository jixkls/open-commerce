package org.opencommerce.storage.service;

import java.util.Arrays;
import java.util.List;
import org.opencommerce.storage.ImageUploadService;
import org.opencommerce.storage.ObjectStorage;
import org.opencommerce.storage.dto.ImageUrls;
import org.opencommerce.storage.dto.ImageVariant;
import org.opencommerce.storage.dto.StoredImage;
import org.opencommerce.storage.helper.StorageKeyValidator;
import org.springframework.stereotype.Service;

@Service
class DefaultImageUploadService implements ImageUploadService {

    private static final List<String> VARIANT_SUFFIXES = Arrays.stream(ImageVariant.values())
            .map(ImageVariant::keySuffix)
            .toList();

    private final ImageProcessor imageProcessor;
    private final MediaAssetUploader mediaAssetUploader;
    private final ObjectStorage objectStorage;

    DefaultImageUploadService(
            ImageProcessor imageProcessor,
            MediaAssetUploader mediaAssetUploader,
            ObjectStorage objectStorage) {
        this.imageProcessor = imageProcessor;
        this.mediaAssetUploader = mediaAssetUploader;
        this.objectStorage = objectStorage;
    }

    @Override
    public StoredImage upload(String folder, byte[] rawBytes, String originalFilename) {
        String validFolder = StorageKeyValidator.validateFolder(folder);
        List<ProcessedAsset> assets = imageProcessor.process(rawBytes, originalFilename);
        String baseKey = mediaAssetUploader.storeAll(validFolder, assets);
        return new StoredImage(baseKey, urlsFor(baseKey));
    }

    @Override
    public void delete(String storageKey) {
        mediaAssetUploader.deleteAll(storageKey, VARIANT_SUFFIXES);
    }

    @Override
    public ImageUrls urlsFor(String storageKey) {
        String validKey = StorageKeyValidator.validateKey(storageKey);
        return new ImageUrls(
                objectStorage.publicUrl(ImageVariant.THUMB.keyFor(validKey)),
                objectStorage.publicUrl(ImageVariant.CARD.keyFor(validKey)),
                objectStorage.publicUrl(ImageVariant.ZOOM.keyFor(validKey)));
    }
}
