package com.techzone.catalog.interfaces.rest.dto;

import com.techzone.catalog.domain.model.CatalogManufacturer;

public record ManufacturerResponse(
        Long id,
        String name,
        String slug,
        String website,
        String contactEmail,
        String phone,
        Boolean isActive,
        Long productCount
) {
    public static ManufacturerResponse from(CatalogManufacturer manufacturer) {
        return new ManufacturerResponse(
                manufacturer.id(), manufacturer.name(), manufacturer.slug(),
                manufacturer.website(), manufacturer.contactEmail(), manufacturer.phone(),
                manufacturer.isActive(), manufacturer.productCount());
    }
}
