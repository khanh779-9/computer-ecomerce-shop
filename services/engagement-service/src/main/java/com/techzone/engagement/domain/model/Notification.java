package com.techzone.engagement.domain.model;

import java.time.Instant;

public record Notification(
        Long id,
        String audience,
        Long customerId,
        Long userId,
        String type,
        String title,
        String message,
        String actionUrl,
        boolean read,
        Instant createdAt,
        Instant readAt
) {
}
