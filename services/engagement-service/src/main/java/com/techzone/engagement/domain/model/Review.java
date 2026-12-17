package com.techzone.engagement.domain.model;

import java.time.Instant;

public record Review(
        Long id,
        Long productId,
        Long customerId,
        Long orderId,
        String userName,
        String userAvatar,
        Integer rating,
        String title,
        String content,
        boolean verifiedPurchase,
        int likesCount,
        String status,
        Instant createdAt
) {
    public static final String STATUS_APPROVED = "APPROVED";
}
