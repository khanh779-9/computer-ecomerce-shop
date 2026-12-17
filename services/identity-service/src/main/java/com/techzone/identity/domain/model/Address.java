package com.techzone.identity.domain.model;

import java.time.Instant;

public record Address(
        Long id,
        Long customerId,
        String label,
        String recipientName,
        String phone,
        String addressLine,
        String province,
        String district,
        String ward,
        boolean isDefault,
        Instant createdAt,
        Instant updatedAt
) {
}
