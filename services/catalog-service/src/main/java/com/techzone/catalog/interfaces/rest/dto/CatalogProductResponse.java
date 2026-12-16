package com.techzone.catalog.interfaces.rest.dto;

import com.techzone.catalog.domain.model.CatalogProduct;

import java.time.Instant;

/** Versioned HTTP representation of a Catalog product. */
public record CatalogProductResponse(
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
        Boolean active,
        Instant publishedAt
) {
    public static CatalogProductResponse from(CatalogProduct product) {
        return new CatalogProductResponse(
                product.id(),
                product.sku(),
                product.name(),
                product.brand(),
                product.category(),
                product.price(),
                product.oldPrice(),
                product.rating(),
                product.reviewCount(),
                product.sold(),
                product.stock(),
                product.art(),
                product.tint(),
                imageUrl(product),
                product.description(),
                product.createdAt(),
                product.brandId(),
                product.categoryId(),
                product.manufacturerId(),
                product.specifications(),
                product.warrantyMonths(),
                product.active(),
                product.publishedAt()
        );
    }

    private static String imageUrl(CatalogProduct product) {
        String candidate = product.imageUrl();
        if (candidate == null || candidate.isBlank()) {
            String art = product.art() != null ? product.art() : "laptop";
            candidate = art.startsWith("/") || art.startsWith("http")
                    ? art
                    : "/images/products/" + art + ".svg";
        }
        return candidate;
    }
}
