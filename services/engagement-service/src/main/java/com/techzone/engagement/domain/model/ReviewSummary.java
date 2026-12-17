package com.techzone.engagement.domain.model;

import java.util.Map;

public record ReviewSummary(
        Double averageRating,
        Long totalReviews,
        Map<Integer, Long> ratingCounts
) {
}
