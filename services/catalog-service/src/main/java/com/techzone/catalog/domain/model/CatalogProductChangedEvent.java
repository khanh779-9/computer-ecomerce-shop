package com.techzone.catalog.domain.model;

import java.time.Instant;
import java.util.Objects;

/** Versioned envelope and semantic payload for a Catalog product change. */
public record CatalogProductChangedEvent(
        String eventId,
        String eventType,
        int eventVersion,
        Instant occurredAt,
        String aggregateType,
        String aggregateId,
        String correlationId,
        String payloadHash,
        String canonicalPayload,
        String operation,
        CatalogProductSnapshot product
) {
    public CatalogProductChangedEvent {
        Objects.requireNonNull(eventId, "eventId must not be null");
        Objects.requireNonNull(eventType, "eventType must not be null");
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        Objects.requireNonNull(aggregateType, "aggregateType must not be null");
        Objects.requireNonNull(aggregateId, "aggregateId must not be null");
        Objects.requireNonNull(payloadHash, "payloadHash must not be null");
        Objects.requireNonNull(canonicalPayload, "canonicalPayload must not be null");
        Objects.requireNonNull(operation, "operation must not be null");
        Objects.requireNonNull(product, "product must not be null");
        if (eventVersion <= 0) {
            throw new IllegalArgumentException("eventVersion must be positive");
        }
    }
}
