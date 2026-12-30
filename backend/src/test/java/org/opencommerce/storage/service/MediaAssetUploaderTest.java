package org.opencommerce.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.opencommerce.storage.ObjectStorage;
import org.opencommerce.storage.error.StorageException;

class MediaAssetUploaderTest {

    @Test
    void storesMultipleAssetsWithContentTypesAndDeletesBySuffixes() {
        RecordingObjectStorage storage = new RecordingObjectStorage();
        MediaAssetUploader uploader = new MediaAssetUploader(storage);
        byte[] videoBytes = "fake-mp4-stream".getBytes(StandardCharsets.UTF_8);
        byte[] posterBytes = "fake-poster-jpeg".getBytes(StandardCharsets.UTF_8);

        String baseKey = uploader.storeAll("videos", List.of(
                new ProcessedAsset(".mp4", videoBytes, "video/mp4"),
                new ProcessedAsset("_poster.jpg", posterBytes, "image/jpeg")));

        assertThat(baseKey).startsWith("videos/");
        assertThat(storage.objects).containsOnlyKeys(baseKey + ".mp4", baseKey + "_poster.jpg");
        assertThat(storage.objects.get(baseKey + ".mp4").content()).isEqualTo(videoBytes);
        assertThat(storage.objects.get(baseKey + ".mp4").contentType()).isEqualTo("video/mp4");
        assertThat(storage.objects.get(baseKey + "_poster.jpg").content()).isEqualTo(posterBytes);
        assertThat(storage.objects.get(baseKey + "_poster.jpg").contentType()).isEqualTo("image/jpeg");

        uploader.deleteAll(baseKey, List.of(".mp4", "_poster.jpg"));

        assertThat(storage.objects).isEmpty();
    }

    @Test
    void rollsBackStoredAssetsWhenLaterUploadFails() {
        RecordingObjectStorage storage = new RecordingObjectStorage(2);
        MediaAssetUploader uploader = new MediaAssetUploader(storage);

        assertThatThrownBy(() -> uploader.storeAll("videos", List.of(
                new ProcessedAsset(".mp4", new byte[] {1, 2, 3}, "video/mp4"),
                new ProcessedAsset("_poster.jpg", new byte[] {4, 5, 6}, "image/jpeg"))))
                .isInstanceOf(StorageException.class);
        assertThat(storage.objects).isEmpty();
    }

    @Test
    void rejectsEmptyAssetListAndInvalidFolder() {
        RecordingObjectStorage storage = new RecordingObjectStorage();
        MediaAssetUploader uploader = new MediaAssetUploader(storage);

        assertThatThrownBy(() -> uploader.storeAll("videos", List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("At least one processed asset");

        assertThatThrownBy(() -> uploader.storeAll("../escape", List.of(
                new ProcessedAsset(".mp4", new byte[] {1}, "video/mp4"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private record StoredEntry(byte[] content, String contentType) {
    }

    private static final class RecordingObjectStorage implements ObjectStorage {

        private final int failOnPutNumber;
        private final Map<String, StoredEntry> objects = new HashMap<>();
        private int puts;

        RecordingObjectStorage() {
            this(Integer.MAX_VALUE);
        }

        RecordingObjectStorage(int failOnPutNumber) {
            this.failOnPutNumber = failOnPutNumber;
        }

        @Override
        public void storePublic(String key, byte[] content, String contentType) {
            puts++;
            if (puts == failOnPutNumber) {
                throw new StorageException("Simulated upload failure");
            }
            objects.put(key, new StoredEntry(content, contentType));
        }

        @Override
        public void deletePublic(String key) {
            objects.remove(key);
        }

        @Override
        public boolean existsPublic(String key) {
            return objects.containsKey(key);
        }

        @Override
        public String publicUrl(String key) {
            return "https://cdn.example.com/" + key;
        }
    }
}
