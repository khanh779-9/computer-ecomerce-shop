package com.techzone.catalog.domain.model;

/** A transactional outbox row ready to be relayed to RabbitMQ. */
public record CatalogOutboxEvent(
        String eventId,
        String eventType,
        int eventVersion,
        String aggregateType,
        String aggregateId,
        String routingKey,
        String payloadHash,
        String envelopeJson
) {
}
