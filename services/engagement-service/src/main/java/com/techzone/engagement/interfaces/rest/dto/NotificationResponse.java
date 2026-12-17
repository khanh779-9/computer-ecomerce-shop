package com.techzone.engagement.interfaces.rest.dto;

import com.techzone.engagement.domain.model.Notification;

import java.time.Instant;

public record NotificationResponse(
        Long id,
        String audience,
        String type,
        String title,
        String message,
        String actionUrl,
        boolean read,
        Instant createdAt,
        Instant readAt
) {
    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(
                n.id(), n.audience(), n.type(), n.title(), n.message(), n.actionUrl(),
                n.read(), n.createdAt(), n.readAt());
    }
}
