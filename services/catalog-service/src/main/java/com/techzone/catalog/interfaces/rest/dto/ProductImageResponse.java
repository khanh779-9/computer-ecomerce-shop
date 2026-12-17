package com.techzone.catalog.interfaces.rest.dto;

import com.techzone.catalog.domain.model.CatalogProductImage;

import java.time.Instant;

public record ProductImageResponse(
        Long id,
        Long productId,
        String url,
        String objectKey,
        String altText,
        Integer sortOrder,
        Boolean isPrimary,
        Instant createdAt
) {
    public static ProductImageResponse from(CatalogProductImage image) {
        return new ProductImageResponse(
                image.id(),
                image.productId(),
                image.url(),
                image.objectKey(),
                image.altText(),
                image.sortOrder(),
                image.isPrimary(),
                image.createdAt());
    }
}
