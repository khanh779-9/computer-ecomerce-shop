package com.techzone.commerce.domain.model;

import java.time.Instant;

public record VoucherRedemption(
        Long id,
        Long voucherId,
        Long orderId,
        Long customerId,
        String voucherCode,
        Long discountAmount,
        String status,
        Instant reservedAt,
        Instant usedAt,
        Instant releasedAt
) {
}
