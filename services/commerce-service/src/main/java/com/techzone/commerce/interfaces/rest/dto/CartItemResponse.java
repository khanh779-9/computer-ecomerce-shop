package com.techzone.commerce.interfaces.rest.dto;

import com.techzone.commerce.domain.model.CartLine;

public record CartItemResponse(
        Long id,
        Long productId,
        String sku,
        String name,
        String brand,
        String category,
        Long price,
        Long oldPrice,
        String art,
        String tint,
        Integer stock,
        Integer quantity,
        Long subtotal
) {
    public static CartItemResponse from(CartLine line) {
        return new CartItemResponse(
                line.id(), line.productId(), line.sku(), line.name(), line.brand(), line.category(),
                line.price(), line.oldPrice(), line.art(), line.tint(), line.stock(),
                line.quantity(), line.subtotal());
    }
}
