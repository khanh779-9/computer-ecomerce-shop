package com.techzone.catalog.domain.model;

import java.time.Instant;
import java.util.Objects;

/** Catalog-owned product model exposed by the read API. */
public record CatalogProduct(
        Long id,
        String sku,
        String name,
        String brand,
        String category,
        Long price,
        Long oldPrice,
        Double rating,
        Integer reviewCount,
        Integer sold,
        Integer stock,
        String art,
        String tint,
        String imageUrl,
        String description,
        Instant createdAt,
        Long brandId,
        Long categoryId,
        Long manufacturerId,
        String specifications,
        Integer warrantyMonths,
        boolean active,
        Instant publishedAt
) {
    public CatalogProduct {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(sku, "sku must not be null");
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(price, "price must not be null");
        if (price < 0) {
            throw new IllegalArgumentException("price must not be negative");
        }
    }
}
