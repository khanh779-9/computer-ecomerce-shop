package com.techzone.orders.application;

import java.util.List;

public record CreateOrderCommand(
        String recipientName,
        String phone,
        String address,
        String note,
        String voucherCode,
        String paymentMethod,
        List<OrderItemCommand> items
) {
    public record OrderItemCommand(Long productId, Integer quantity) {
    }
}
