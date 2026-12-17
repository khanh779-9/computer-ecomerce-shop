package com.techzone.engagement.domain.model;

import java.time.Instant;

public record WarrantyClaim(
        Long id,
        Long warrantyId,
        String rmaCode,
        String issue,
        String status,
        Instant receivedAt,
        Instant resolvedAt
) {
    public static final String STATUS_RECEIVED = "RECEIVED";
    public static final String STATUS_DIAGNOSED = "DIAGNOSED";
    public static final String STATUS_REPAIRING = "REPAIRING";
    public static final String STATUS_TESTING = "TESTING";
    public static final String STATUS_RESOLVED = "RESOLVED";
}
