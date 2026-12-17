package com.techzone.payment.interfaces.rest.dto;

import com.techzone.payment.domain.model.PaymentTransaction;

import java.time.Instant;

public record PaymentTransactionResponse(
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
    public static PaymentTransactionResponse from(PaymentTransaction t) {
        return new PaymentTransactionResponse(
                t.id(), t.orderId(), t.provider(), t.idempotencyKey(), t.requestHash(),
                t.paymentUrl(), t.providerReference(), t.providerTransactionNo(), t.amount(),
                t.currency(), t.status(), t.bankCode(), t.expiresAt(), t.completedAt(),
                t.providerPaidAt(), t.createdAt(), t.updatedAt());
    }
}
