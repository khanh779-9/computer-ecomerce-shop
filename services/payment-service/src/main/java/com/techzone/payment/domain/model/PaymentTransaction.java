package com.techzone.payment.domain.model;

import java.time.Instant;

public record PaymentTransaction(
        Long id,
        Long orderId,
        String provider,
        String idempotencyKey,
        String requestHash,
        String paymentUrl,
        String providerReference,
        String providerTransactionNo,
        Long amount,
        String currency,
        String status,
        String bankCode,
        Instant expiresAt,
        Instant completedAt,
        Instant providerPaidAt,
        Instant createdAt,
        Instant updatedAt
) {
}
