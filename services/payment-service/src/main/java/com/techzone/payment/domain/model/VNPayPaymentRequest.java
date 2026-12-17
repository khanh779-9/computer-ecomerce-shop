package com.techzone.payment.domain.model;

public record VNPayPaymentRequest(
        Long orderId,
        String bankCode,
        String accessToken
) {
}
