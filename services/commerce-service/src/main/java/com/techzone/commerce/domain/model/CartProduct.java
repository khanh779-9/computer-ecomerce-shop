package com.techzone.commerce.domain.model;

public record CartProduct(
        Long id,
        String sku,
        String name,
        String brand,
        String category,
        Long price,
        Long oldPrice,
        String art,
        String tint,
        Integer stock,
        boolean active
) {
}
