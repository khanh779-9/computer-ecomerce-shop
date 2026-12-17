package com.techzone.payment.domain.model;

import java.time.Instant;

public record PaymentUrlRequest(
        Long orderId,
        Long total,
        String providerReference,
        String bankCode,
        String ipAddress,
        Instant createdAt,
        Instant expiresAt
) {
}
