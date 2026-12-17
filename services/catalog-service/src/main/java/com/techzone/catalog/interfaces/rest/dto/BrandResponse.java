package com.techzone.catalog.interfaces.rest.dto;

import com.techzone.catalog.domain.model.CatalogBrand;

public record BrandResponse(
        Long id,
        String name,
        String slug,
        Boolean isActive,
        Long productCount,
        Long totalStock,
        Long totalSold
) {
    public static BrandResponse from(CatalogBrand brand) {
        return new BrandResponse(
                brand.id(), brand.name(), brand.slug(), brand.isActive(),
                brand.productCount(), brand.totalStock(), brand.totalSold());
    }
}
