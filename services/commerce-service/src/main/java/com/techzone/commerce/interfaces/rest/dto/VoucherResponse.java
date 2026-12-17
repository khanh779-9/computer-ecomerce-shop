package com.techzone.commerce.interfaces.rest.dto;

import com.techzone.commerce.domain.model.Voucher;

import java.time.Instant;

public record VoucherResponse(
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
    public static VoucherResponse from(Voucher voucher) {
        return new VoucherResponse(
                voucher.id(), voucher.code(), voucher.description(), voucher.discountAmount(),
                voucher.discountPercent(), voucher.minOrderAmount(), voucher.isFreeShip(),
                voucher.isActive(), voucher.startsAt(), voucher.expiresAt(), voucher.maxUsage(),
                voucher.maxUsagePerCustomer(), voucher.usedCount(), voucher.createdAt());
    }
}
