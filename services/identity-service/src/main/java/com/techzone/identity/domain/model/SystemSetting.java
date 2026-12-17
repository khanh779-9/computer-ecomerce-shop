package com.techzone.identity.domain.model;

import java.time.Instant;

public record SystemSetting(
        Long id,
        String key,
        String value,
        String valueType,
        String description,
        boolean isPublic,
        Long updatedBy,
        Instant createdAt,
        Instant updatedAt
) {
}
