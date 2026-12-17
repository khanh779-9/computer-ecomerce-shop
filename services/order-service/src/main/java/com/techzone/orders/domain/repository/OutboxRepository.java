package com.techzone.orders.domain.repository;

public interface OutboxRepository {
    void append(String eventKey, String aggregateType, String aggregateId, String eventType,
                String payloadJson, String correlationId);
}
