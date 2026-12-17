package com.techzone.catalog.domain.exception;

/** Raised when the object storage backend cannot persist an image. */
public class ImageStorageException extends RuntimeException {

    public ImageStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
