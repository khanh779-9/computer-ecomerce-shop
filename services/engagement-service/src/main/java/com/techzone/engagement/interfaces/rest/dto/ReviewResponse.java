package com.techzone.engagement.interfaces.rest.dto;

import com.techzone.engagement.domain.model.Review;

import java.time.Instant;

public record ReviewResponse(
        Long id,
        Long productId,
        Long userId,
        Long orderId,
        String userName,
        String userAvatar,
        Integer rating,
        String title,
        String content,
        Boolean isVerifiedPurchase,
        Integer likesCount,
        String status,
        Instant createdAt
) {
    public static ReviewResponse from(Review r) {
        return new ReviewResponse(
                r.id(), r.productId(), r.customerId(), r.orderId(), r.userName(), r.userAvatar(),
                r.rating(), r.title(), r.content(), r.verifiedPurchase(), r.likesCount(),
                r.status(), r.createdAt());
    }
}
