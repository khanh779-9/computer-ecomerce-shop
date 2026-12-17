package com.techzone.orders.interfaces.rest.dto;

import com.techzone.orders.domain.model.Order;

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
) {
    public static OrderResponse from(Order order, String accessToken) {
        return new OrderResponse(
                order.id(),
                order.status().name(),
                order.paymentMethod(),
                order.recipientName(),
                order.phone(),
                order.address(),
                order.note(),
                order.voucherCode(),
                order.discountAmount(),
                order.subtotal(),
                order.shippingFee(),
                order.total(),
                order.createdAt(),
                order.items().stream().map(OrderItemResponse::from).toList(),
                accessToken,
                order.paymentDeadlineAt()
        );
    }
}
