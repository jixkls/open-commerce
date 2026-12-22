package org.opencommerce.storage.error;

/**
 * Thrown when reading from, writing to, or deleting from the underlying storage backend fails.
 */
public class ImageStorageException extends RuntimeException {

    public ImageStorageException(String message) {
        super(message);
    }

    public ImageStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
