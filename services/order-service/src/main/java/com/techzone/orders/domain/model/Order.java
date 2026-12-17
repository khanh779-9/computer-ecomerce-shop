package com.techzone.orders.domain.model;

import java.time.Instant;
import java.util.List;

public record Order(
        Long id,
        Long customerId,
        OrderStatus status,
        String paymentMethod,
        String recipientName,
        String phone,
        String address,
        String note,
        String voucherCode,
        Long discountAmount,
        Long subtotal,
        Long shippingFee,
        Long total,
        String idempotencyKey,
        String idempotencyOwner,
        String requestHash,
        Instant stockRestoredAt,
        Instant paymentDeadlineAt,
        Instant deletedAt,
        Long version,
        Long capturedPaymentTransactionId,
        Instant createdAt,
        Instant updatedAt,
        List<OrderItem> items
) {
    public Order withId(Long newId, List<OrderItem> newItems) {
        return new Order(newId, customerId, status, paymentMethod, recipientName, phone, address,
                note, voucherCode, discountAmount, subtotal, shippingFee, total, idempotencyKey,
                idempotencyOwner, requestHash, stockRestoredAt, paymentDeadlineAt, deletedAt,
                version, capturedPaymentTransactionId, createdAt, updatedAt, newItems);
    }

    public Order withStatus(OrderStatus newStatus, Instant now) {
        return new Order(id, customerId, newStatus, paymentMethod, recipientName, phone, address,
                note, voucherCode, discountAmount, subtotal, shippingFee, total, idempotencyKey,
                idempotencyOwner, requestHash, stockRestoredAt, paymentDeadlineAt, deletedAt,
                version, capturedPaymentTransactionId, createdAt, now, items);
    }

    public Order withTotals(String code, long newDiscount, long newShipping, long newTotal, Instant now) {
        return new Order(id, customerId, status, paymentMethod, recipientName, phone, address,
                note, code, newDiscount, subtotal, newShipping, newTotal, idempotencyKey,
                idempotencyOwner, requestHash, stockRestoredAt, paymentDeadlineAt, deletedAt,
                version, capturedPaymentTransactionId, createdAt, now, items);
    }

    public Order withSubtotal(long newSubtotal) {
        return new Order(id, customerId, status, paymentMethod, recipientName, phone, address,
                note, voucherCode, discountAmount, newSubtotal, shippingFee, total, idempotencyKey,
                idempotencyOwner, requestHash, stockRestoredAt, paymentDeadlineAt, deletedAt,
                version, capturedPaymentTransactionId, createdAt, updatedAt, items);
    }

    public Order withCompensation(Instant restoredAt, List<OrderItem> newItems, Instant now) {
        return new Order(id, customerId, status, paymentMethod, recipientName, phone, address,
                note, voucherCode, discountAmount, subtotal, shippingFee, total, idempotencyKey,
                idempotencyOwner, requestHash, restoredAt, paymentDeadlineAt, deletedAt,
                version, capturedPaymentTransactionId, createdAt, now, newItems);
    }

    public Order withDeletedAt(Instant at, Instant now) {
        return new Order(id, customerId, status, paymentMethod, recipientName, phone, address,
                note, voucherCode, discountAmount, subtotal, shippingFee, total, idempotencyKey,
                idempotencyOwner, requestHash, stockRestoredAt, paymentDeadlineAt, at,
                version, capturedPaymentTransactionId, createdAt, now, items);
    }

    public Order withCapturedPayment(Long transactionId, OrderStatus newStatus, Instant now) {
        return new Order(id, customerId, newStatus, paymentMethod, recipientName, phone, address,
                note, voucherCode, discountAmount, subtotal, shippingFee, total, idempotencyKey,
                idempotencyOwner, requestHash, stockRestoredAt, paymentDeadlineAt, deletedAt,
                version, transactionId, createdAt, now, items);
    }
}
