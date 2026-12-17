package com.techzone.engagement.domain.model;

import java.time.Instant;

public record Warranty(
        Long id,
        Long serialId,
        Integer warrantyMonths,
        Instant startsAt,
        Instant expiresAt,
        String status,
        Instant createdAt,
        Instant updatedAt
) {
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_IN_REPAIR = "IN_REPAIR";
    public static final String STATUS_READY_FOR_PICKUP = "READY_FOR_PICKUP";
    public static final String STATUS_EXPIRED = "EXPIRED";

    public String effectiveStatus(Instant now) {
        if (STATUS_ACTIVE.equals(status) && expiresAt != null && expiresAt.isBefore(now)) {
            return STATUS_EXPIRED;
        }
        return status;
    }
}
