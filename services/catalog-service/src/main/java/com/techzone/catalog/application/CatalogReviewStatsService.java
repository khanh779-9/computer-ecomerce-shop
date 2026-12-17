package com.techzone.catalog.application;

import com.techzone.catalog.domain.exception.ProductNotFoundException;
import com.techzone.catalog.domain.repository.CatalogProductRepository;

/** Applies aggregated review statistics pushed by the Engagement owner. */
public final class CatalogReviewStatsService {

    private final CatalogProductRepository repository;

    public CatalogReviewStatsService(CatalogProductRepository repository) {
        this.repository = repository;
    }

    public void updateReviewStats(Long productId, Double rating, Integer reviewCount) {
        if (productId == null) {
            throw new IllegalArgumentException("Thiếu mã sản phẩm");
        }
        if (rating == null || rating < 0.0 || rating > 5.0) {
            throw new IllegalArgumentException("Điểm đánh giá phải trong khoảng 0-5");
        }
        if (reviewCount == null || reviewCount < 0) {
            throw new IllegalArgumentException("Số lượng đánh giá không hợp lệ");
        }
        repository.updateReviewStats(productId, rating, reviewCount)
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }
}
