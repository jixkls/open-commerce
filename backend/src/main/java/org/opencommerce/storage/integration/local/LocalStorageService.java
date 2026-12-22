package org.opencommerce.storage.integration.local;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import org.opencommerce.storage.StorageService;
import org.opencommerce.storage.config.StorageProperties;
import org.opencommerce.storage.error.ImageStorageException;
import org.opencommerce.storage.helper.StorageKeyValidator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(prefix = "opencommerce.storage", name = "type", havingValue = "local", matchIfMissing = true)
class LocalStorageService implements StorageService {

    private final Path rootDir;
    private final String publicBaseUrl;

    LocalStorageService(StorageProperties properties) {
        this.rootDir = Path.of(properties.local().rootDir()).toAbsolutePath().normalize();
        this.publicBaseUrl = StorageKeyValidator.normalizeBaseUrl(properties.local().publicBaseUrl());
    }

    @Override
    public void storePublic(String key, byte[] content, String contentType) {
        Path target = resolveContained(key);
        Path tempFile = null;
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            tempFile = Files.createTempFile(parent != null ? parent : rootDir, ".upload-", ".tmp");
            Files.write(tempFile, content);
            try {
                Files.move(tempFile, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            cleanupTempFile(tempFile);
            throw new ImageStorageException("Failed to store local media file: " + key, ex);
        }
    }

    @Override
    public void deletePublic(String key) {
        Path target = resolveContained(key);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            throw new ImageStorageException("Failed to delete local media file: " + key, ex);
        }
    }

    @Override
    public boolean existsPublic(String key) {
        Path target = resolveContained(key);
        return Files.isRegularFile(target);
    }

    @Override
    public String publicUrl(String key) {
        String validKey = StorageKeyValidator.validateKey(key);
        return publicBaseUrl + "/" + validKey;
    }

    Optional<byte[]> readPublic(String key) {
        Path target = resolveContained(key);
        if (!Files.isRegularFile(target)) {
            return Optional.empty();
        }
        try {
            Path realRoot = rootDir.toRealPath();
            Path realTarget = target.toRealPath();
            if (!realTarget.startsWith(realRoot)) {
                return Optional.empty();
            }
            return Optional.of(Files.readAllBytes(realTarget));
        } catch (IOException ex) {
            throw new ImageStorageException("Failed to read local media file: " + key, ex);
        }
    }

    private Path resolveContained(String key) {
        String validKey = StorageKeyValidator.validateKey(key);
        Path target = rootDir.resolve(validKey).normalize();
        if (!target.startsWith(rootDir)) {
            throw new IllegalArgumentException("Storage key escapes root directory: " + key);
        }
        return target;
    }

    private static void cleanupTempFile(Path tempFile) {
        if (tempFile == null) {
            return;
        }
        try {
            Files.deleteIfExists(tempFile);
        } catch (IOException ignored) {
            // Best-effort cleanup of temp file.
        }
    }
}
