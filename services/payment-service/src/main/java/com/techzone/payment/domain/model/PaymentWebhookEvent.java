package com.techzone.payment.domain.model;

import java.time.Instant;

public record PaymentWebhookEvent(
        Long id,
        String eventKey,
        String provider,
        String providerReference,
        String providerTransactionNo,
        String eventType,
        String payloadHash,
        String payload,
        String status,
        String processingResult,
        String errorMessage,
        Instant receivedAt,
        Instant processedAt
) {
}
