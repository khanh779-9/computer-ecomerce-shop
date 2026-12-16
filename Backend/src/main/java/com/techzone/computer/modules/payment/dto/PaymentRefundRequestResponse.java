package com.techzone.computer.modules.payment.dto;

import java.time.Instant;

public record PaymentRefundRequestResponse(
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
