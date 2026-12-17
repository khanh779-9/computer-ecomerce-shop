package com.techzone.payment.interfaces.rest.dto;

import com.techzone.payment.domain.model.PaymentWebhookEvent;

import java.time.Instant;

public record PaymentWebhookEventResponse(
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
    public static PaymentWebhookEventResponse from(PaymentWebhookEvent w) {
        return new PaymentWebhookEventResponse(
                w.id(), w.eventKey(), w.provider(), w.providerReference(),
                w.providerTransactionNo(), w.eventType(), w.payloadHash(), w.payload(),
                w.status(), w.processingResult(), w.errorMessage(), w.receivedAt(), w.processedAt());
    }
}
