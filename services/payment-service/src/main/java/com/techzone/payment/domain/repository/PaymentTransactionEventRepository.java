package com.techzone.payment.domain.repository;

import java.time.Instant;

public interface PaymentTransactionEventRepository {
    void insert(Long paymentTransactionId, Long webhookEventId, String eventType,
                String fromStatus, String toStatus, String details, Instant createdAt);
}
