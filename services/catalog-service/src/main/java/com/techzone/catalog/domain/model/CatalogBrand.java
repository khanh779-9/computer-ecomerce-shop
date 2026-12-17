package com.techzone.catalog.domain.model;

/** Brand aggregate plus catalogue statistics exposed by the legacy API. */
public record CatalogBrand(
        Long id,
        String name,
        String slug,
        Boolean isActive,
        Long productCount,
        Long totalStock,
        Long totalSold
) {
}
