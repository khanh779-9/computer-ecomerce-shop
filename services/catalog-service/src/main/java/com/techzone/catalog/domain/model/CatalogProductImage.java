package com.techzone.catalog.domain.model;

import java.time.Instant;

/** A product gallery image owned by Catalog. */
public record CatalogProductImage(
        Long id,
        Long productId,
        String url,
        String objectKey,
        String altText,
        Integer sortOrder,
        Boolean isPrimary,
        Instant createdAt
) {
}
