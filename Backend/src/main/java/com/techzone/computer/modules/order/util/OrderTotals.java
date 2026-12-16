package com.techzone.computer.modules.order.util;

public final class OrderTotals {

    public static final long FREE_SHIP_THRESHOLD = 500000L;
    public static final long SHIPPING_FEE = 30000L;

    private OrderTotals() {}

    public static long shippingFee(long subtotal) {
        return subtotal >= FREE_SHIP_THRESHOLD ? 0L : SHIPPING_FEE;
    }

    public static long calculate(long subtotal, long discountAmount, boolean freeShip) {
        long safeSubtotal = Math.max(0L, subtotal);
        long safeDiscount = Math.max(0L, discountAmount);
        long payable = safeSubtotal - Math.min(safeDiscount, safeSubtotal);
        long ship = freeShip ? 0L : shippingFee(safeSubtotal);
        try {
            return Math.addExact(payable, ship);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Tổng tiền đơn hàng vượt quá giới hạn cho phép");
        }
    }
}
