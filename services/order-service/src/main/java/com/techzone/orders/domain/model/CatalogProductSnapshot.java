package com.techzone.orders.domain.model;

/** Event-carried product facts from the Catalog owner. */
public record CatalogProductSnapshot(
        Long productId,
        String name,
        Long price,
        int stock,
        boolean active
) {
}
