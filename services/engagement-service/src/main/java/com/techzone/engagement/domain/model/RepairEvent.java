package com.techzone.engagement.domain.model;

import java.time.Instant;

public record RepairEvent(
        Long id,
        Long claimId,
        Integer stepOrder,
        String title,
        String description,
        Instant eventAt,
        boolean completed
) {
}
