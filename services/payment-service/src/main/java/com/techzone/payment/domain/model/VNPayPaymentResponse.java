package com.techzone.payment.domain.model;

public record VNPayPaymentResponse(
        String status,
        String message,
        String paymentUrl
) {
}
