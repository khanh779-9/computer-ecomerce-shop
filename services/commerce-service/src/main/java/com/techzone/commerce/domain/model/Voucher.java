package com.techzone.commerce.domain.model;

import java.time.Instant;

public record Voucher(
        Long id,
        String code,
        String description,
        Long discountAmount,
        Integer discountPercent,
        Long minOrderAmount,
        Boolean isFreeShip,
        Boolean isActive,
        Instant startsAt,
        Instant expiresAt,
        Integer maxUsage,
        Integer maxUsagePerCustomer,
        Integer usedCount,
        Instant createdAt
) {
}
