package com.techzone.catalog.domain.model;

import java.time.Instant;

/** Writable product state supplied by Catalog administration use cases. */
public record CatalogProductDraft(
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
        Long brandId,
        Long categoryId,
        Long manufacturerId,
        String specifications,
        Integer warrantyMonths,
        Boolean active,
        Instant publishedAt
) {
}
