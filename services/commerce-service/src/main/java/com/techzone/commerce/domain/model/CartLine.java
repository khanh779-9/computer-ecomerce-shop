package com.techzone.commerce.domain.model;

public record CartLine(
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
}
