package com.techzone.computer.modules.payment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record VNPayPaymentRequest(
        @NotNull(message = "orderId không được để trống")
        Long orderId,
        @Size(max = 20) String bankCode,
        @Size(max = 512) String accessToken
) {
    public VNPayPaymentRequest(Long orderId, String bankCode) {
        this(orderId, bankCode, null);
    }
}
