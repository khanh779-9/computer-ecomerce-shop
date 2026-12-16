package com.techzone.computer.modules.order.dto;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;

public record OrderResponse(
        Long id,
        String status,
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
        Instant createdAt,
        List<OrderItemResponse> items,
        String accessToken,
        Instant paymentDeadlineAt
) implements Serializable {
    public OrderResponse(
            Long id,
            String status,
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
            Instant createdAt,
            List<OrderItemResponse> items) {
        this(id, status, paymentMethod, recipientName, phone, address, note, voucherCode,
                discountAmount, subtotal, shippingFee, total, createdAt, items, null, null);
    }

    public OrderResponse(
            Long id,
            String status,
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
            Instant createdAt,
            List<OrderItemResponse> items,
            Instant paymentDeadlineAt) {
        this(id, status, paymentMethod, recipientName, phone, address, note, voucherCode,
                discountAmount, subtotal, shippingFee, total, createdAt, items, null,
                paymentDeadlineAt);
    }

    public OrderResponse withAccessToken(String token) {
        return new OrderResponse(id, status, paymentMethod, recipientName, phone, address, note,
                voucherCode, discountAmount, subtotal, shippingFee, total, createdAt, items, token,
                paymentDeadlineAt);
    }
}
