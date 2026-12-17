package com.techzone.orders.application;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderTotalsTest {

    @Test
    void shippingIsFreeFromThreshold() {
        assertEquals(30_000L, OrderTotals.shippingFee(499_999L));
        assertEquals(0L, OrderTotals.shippingFee(500_000L));
    }

    @Test
    void discountIsCappedAtSubtotal() {
        assertEquals(30_000L, OrderTotals.calculate(100_000L, 200_000L, false));
        assertEquals(50_000L, OrderTotals.calculate(100_000L, 50_000L, true));
        assertEquals(500_000L, OrderTotals.calculate(500_000L, 0L, false));
        assertEquals(529_999L, OrderTotals.calculate(499_999L, 0L, false));
    }
}
