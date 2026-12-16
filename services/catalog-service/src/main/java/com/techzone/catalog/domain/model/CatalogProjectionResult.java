package com.techzone.catalog.domain.model;

/**
 * Outcome of applying one Catalog event. STALE means the event was valid but
 * an already-applied newer source version won the ordering race. CONFLICT
 * means the event identity or source version was reused with different data.
 */
public enum CatalogProjectionResult {
    APPLIED,
    DUPLICATE,
    STALE,
    CONFLICT
}
