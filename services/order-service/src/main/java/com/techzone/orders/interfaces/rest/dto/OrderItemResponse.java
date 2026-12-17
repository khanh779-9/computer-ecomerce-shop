package com.techzone.orders.interfaces.rest.dto;

import com.techzone.orders.domain.model.OrderItem;

public record OrderItemResponse(
        Long id,
        Long productId,
        String productName,
        Long unitPrice,
        Integer quantity,
        Long total
) {
    public static OrderItemResponse from(OrderItem item) {
        return new OrderItemResponse(
                item.id(), item.productId(), item.productName(), item.unitPrice(),
                item.quantity(), item.lineTotal());
    }
}
