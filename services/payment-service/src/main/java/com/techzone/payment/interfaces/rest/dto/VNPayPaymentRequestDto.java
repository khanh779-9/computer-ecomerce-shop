package com.techzone.payment.interfaces.rest.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record VNPayPaymentRequestDto(
        @NotNull(message = "orderId không được để trống") Long orderId,
        @Size(max = 20) String bankCode,
        @Size(max = 512) String accessToken
) {
}
