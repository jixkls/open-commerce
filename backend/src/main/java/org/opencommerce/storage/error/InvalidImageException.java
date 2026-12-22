package org.opencommerce.storage.error;

import org.opencommerce.shared.error.BusinessException;

/**
 * Thrown when an uploaded image fails format, size, dimension, or decoding validation.
 */
public class InvalidImageException extends BusinessException {

    public static final String CODE = "invalid-image";

    public InvalidImageException(String message) {
        super(CODE, message);
    }
}
