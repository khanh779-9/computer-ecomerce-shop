package com.techzone.catalog.domain.model;

import java.time.Instant;
import java.util.Objects;

/** Complete product state carried by a Catalog change event. */
public record CatalogProductSnapshot(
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
        Instant updatedAt,
        Long brandId,
        Long categoryId,
        Long manufacturerId,
        String specifications,
        Integer warrantyMonths,
        boolean active,
        Instant publishedAt,
        long catalogVersion
) {
    public CatalogProductSnapshot {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(sku, "sku must not be null");
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(price, "price must not be null");
        Objects.requireNonNull(reviewCount, "reviewCount must not be null");
        Objects.requireNonNull(sold, "sold must not be null");
        Objects.requireNonNull(stock, "stock must not be null");
        Objects.requireNonNull(warrantyMonths, "warrantyMonths must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        if (id <= 0) {
            throw new IllegalArgumentException("id must be positive");
        }
        if (price < 0) {
            throw new IllegalArgumentException("price must not be negative");
        }
        if (reviewCount < 0 || sold < 0 || stock < 0) {
            throw new IllegalArgumentException("product counters must not be negative");
        }
        if (warrantyMonths < 0) {
            throw new IllegalArgumentException("warrantyMonths must not be negative");
        }
        if (catalogVersion <= 0) {
            throw new IllegalArgumentException("catalogVersion must be positive");
        }
        if (updatedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("updatedAt must not be before createdAt");
        }
    }
}
