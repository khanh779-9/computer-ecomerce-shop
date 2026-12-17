package com.techzone.engagement.domain.model;

import java.time.Instant;

public record RepairStep(
        String step,
        String title,
        String description,
        Boolean completed,
        Instant eventAt
) {
}
