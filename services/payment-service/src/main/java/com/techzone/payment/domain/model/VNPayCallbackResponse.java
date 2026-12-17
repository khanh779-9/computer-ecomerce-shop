package com.techzone.payment.domain.model;

public record VNPayCallbackResponse(
        String status,
        String message,
        Long orderId,
        String transactionNo,
        String bankCode,
        Long amount,
        String responseCode
) {
}
