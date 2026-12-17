package com.techzone.engagement.domain.model;

public record ProductSnapshot(
        Long id,
        String sku,
        String name,
        String brand,
        String category,
        long price,
        Long oldPrice,
        double rating,
        int reviewCount,
        int sold,
        int stock,
        String art,
        String tint,
        String imageUrl,
        String description,
        boolean active
) {
    /** Minimal constructor used by warranty flows that only need descriptive facts. */
    public ProductSnapshot(Long id, String name, String brand, String category) {
        this(id, "", name, brand, category, 0L, null, 5.0, 0, 0, 0,
                null, null, null, null, true);
    }
}
