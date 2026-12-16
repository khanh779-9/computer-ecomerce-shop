package com.techzone.computer.modules.order.dto;

/**
 * Result of an atomic unpaid-order cancellation attempt.
 *
 * @param order current order snapshot after the row lock was released
 * @param cancelledNow true only when this transaction performed the
 *                     PENDING/CONFIRMED -> CANCELLED transition
 */
public record OrderCancellationResult(OrderResponse order, boolean cancelledNow) {
}
