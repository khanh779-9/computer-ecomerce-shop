package com.techzone.payment.domain.repository;

import java.util.Map;

public interface PaymentOutboxRepository {
    void enqueue(String eventKey, String aggregateType, String aggregateId,
                 String eventType, Map<String, Object> payload, String correlationId);
}
