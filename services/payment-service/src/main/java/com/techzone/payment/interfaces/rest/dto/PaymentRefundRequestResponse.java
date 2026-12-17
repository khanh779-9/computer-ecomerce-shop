package com.techzone.payment.interfaces.rest.dto;

import com.techzone.payment.domain.model.PaymentRefundRequest;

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
    public static PaymentRefundRequestResponse from(PaymentRefundRequest r) {
        return new PaymentRefundRequestResponse(
                r.id(), r.orderId(), r.paymentTransactionId(), r.provider(), r.providerReference(),
                r.amount(), r.currency(), r.reason(), r.status(), r.lastError(), r.requestedAt(),
                r.updatedAt(), r.completedAt());
    }
}
