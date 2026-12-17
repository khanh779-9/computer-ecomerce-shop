package com.techzone.commerce.domain.model;

/** Event-carried product facts from the Catalog owner. */
public record CatalogProductSnapshot(
        Long productId,
        String sku,
        String name,
        String brand,
        String category,
        Long price,
        Long oldPrice,
        String art,
        String tint,
        int stock,
        boolean active
) {
}
