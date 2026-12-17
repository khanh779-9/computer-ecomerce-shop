package com.techzone.engagement.interfaces.rest.dto;

import com.techzone.engagement.domain.model.ReviewSummary;

import java.util.Map;

public record ReviewSummaryResponse(
        Double averageRating,
        Long totalReviews,
        Map<Integer, Long> ratingCounts
) {
    public static ReviewSummaryResponse from(ReviewSummary summary) {
        return new ReviewSummaryResponse(
                summary.averageRating(), summary.totalReviews(), summary.ratingCounts());
    }
}
