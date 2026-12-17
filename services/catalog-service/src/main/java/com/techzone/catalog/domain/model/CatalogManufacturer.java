package com.techzone.catalog.domain.model;

/** Manufacturer aggregate plus linked product count. */
public record CatalogManufacturer(
        Long id,
        String name,
        String slug,
        String website,
        String contactEmail,
        String phone,
        Boolean isActive,
        Long productCount
) {
}
