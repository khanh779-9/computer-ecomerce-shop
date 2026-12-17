package com.techzone.engagement.domain.port;

/** Propagates aggregated review stats to the Catalog owner. */
public interface CatalogReviewStatsPort {
    void updateReviewStats(Long productId, double rating, int reviewCount);
}
