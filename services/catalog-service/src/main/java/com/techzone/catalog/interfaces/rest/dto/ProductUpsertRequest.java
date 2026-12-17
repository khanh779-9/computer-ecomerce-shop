package com.techzone.catalog.interfaces.rest.dto;

import com.techzone.catalog.domain.model.CatalogProductDraft;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** Legacy-compatible payload for POST/PUT /api/products. */
public record ProductUpsertRequest(
        @Size(max = 50) String sku,
        @NotBlank String name,
        @Size(max = 100) String brand,
        @NotBlank @Size(max = 100) String category,
        @NotNull @Positive Long price,
        Long oldPrice,
        Double rating,
        @PositiveOrZero Integer reviewCount,
        @PositiveOrZero Integer sold,
        @PositiveOrZero Integer stock,
        @Size(max = 50) String art,
        @Size(max = 30) String tint,
        @Size(max = 500) String imageUrl,
        String description,
        Long brandId,
        Long categoryId,
        Long manufacturerId,
        String specifications,
        Integer warrantyMonths,
        Boolean active,
        Instant publishedAt
) {
    public CatalogProductDraft toDraft() {
        return new CatalogProductDraft(
                sku, name, brand, category, price, oldPrice, rating, reviewCount, sold, stock,
                art, tint, imageUrl, description, brandId, categoryId, manufacturerId,
                specifications, warrantyMonths, active, publishedAt);
    }
}
