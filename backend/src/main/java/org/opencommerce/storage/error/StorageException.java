package org.opencommerce.storage.error;

/**
 * Thrown when reading from, writing to, or deleting from the underlying storage backend fails.
 */
public class StorageException extends RuntimeException {

    public StorageException(String message) {
        super(message);
    }

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
