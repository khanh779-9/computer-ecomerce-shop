package com.techzone.catalog.domain.exception;

/** Raised when a catalog write violates a uniqueness/business invariant. */
public class CatalogConflictException extends RuntimeException {

    public CatalogConflictException(String message) {
        super(message);
    }
}
