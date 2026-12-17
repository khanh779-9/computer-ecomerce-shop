package com.techzone.orders.domain.model;

import java.time.Instant;

public record OrderItem(
        Long id,
        Long orderId,
        Long productId,
        String productName,
        Long unitPrice,
        Integer quantity,
        String stockCompensationStatus,
        String stockCompensationError,
        Instant stockRestoredAt
) {
    public static OrderItem newItem(Long productId, String productName, Long unitPrice, Integer quantity) {
        return new OrderItem(null, null, productId, productName, unitPrice, quantity, null, null, null);
    }

    public OrderItem withOrderId(Long newOrderId) {
        return new OrderItem(id, newOrderId, productId, productName, unitPrice, quantity,
                stockCompensationStatus, stockCompensationError, stockRestoredAt);
    }

    public OrderItem withId(Long newId) {
        return new OrderItem(newId, orderId, productId, productName, unitPrice, quantity,
                stockCompensationStatus, stockCompensationError, stockRestoredAt);
    }

    public OrderItem compensated(String status, String error, Instant at) {
        return new OrderItem(id, orderId, productId, productName, unitPrice, quantity,
                status, error, at);
    }

    public long lineTotal() {
        try {
            return Math.multiplyExact(unitPrice, quantity);
        } catch (ArithmeticException e) {
            throw new IllegalStateException("Tổng tiền của một sản phẩm vượt quá giới hạn cho phép");
        }
    }
}
