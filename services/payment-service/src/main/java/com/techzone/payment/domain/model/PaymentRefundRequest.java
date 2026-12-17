package com.techzone.payment.domain.model;

import java.time.Instant;

public record PaymentRefundRequest(
        Long id,
        Long orderId,
        Long paymentTransactionId,
        String provider,
        String providerReference,
        Long amount,
        String currency,
        String reason,
        String status,
        String lastError,
        Instant requestedAt,
        Instant updatedAt,
        Instant completedAt
) {
}
