package com.techzone.computer.modules.voucher.entity;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoucherRedemptionTest {

    @Test
    void builderAppliesFinancialReservationDefaults() {
        Instant beforeBuild = Instant.now();

        VoucherRedemption redemption = VoucherRedemption.builder()
                .voucherId(7L)
                .orderId(42L)
                .voucherCode("TECHZONE50")
                .build();

        assertEquals(0L, redemption.getDiscountAmount());
        assertEquals(VoucherRedemptionStatus.RESERVED, redemption.getStatus());
        assertNotNull(redemption.getReservedAt());
        assertTrue(!redemption.getReservedAt().isBefore(beforeBuild));
    }

    @Test
    void builderAllowsExplicitReservationValues() {
        Instant reservedAt = Instant.parse("2026-12-16T00:00:00Z");

        VoucherRedemption redemption = VoucherRedemption.builder()
                .discountAmount(50_000L)
                .status(VoucherRedemptionStatus.RELEASED)
                .reservedAt(reservedAt)
                .build();

        assertEquals(50_000L, redemption.getDiscountAmount());
        assertEquals(VoucherRedemptionStatus.RELEASED, redemption.getStatus());
        assertEquals(reservedAt, redemption.getReservedAt());
    }
}
