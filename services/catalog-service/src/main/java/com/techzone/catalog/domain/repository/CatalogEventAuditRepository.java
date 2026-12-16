package com.techzone.catalog.domain.repository;

import com.techzone.catalog.domain.model.CatalogProductChangedEvent;

/** Durable failure/rejection audit port used by the broker adapter. */
public interface CatalogEventAuditRepository {

    void recordFailure(CatalogProductChangedEvent event, String error);

    void recordRejection(
            String eventId,
            String eventType,
            String payloadHash,
            String correlationId,
            String reason
    );
}
