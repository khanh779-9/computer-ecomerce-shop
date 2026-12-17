package com.techzone.identity.domain.model;

import java.time.Instant;

public record NewCustomerAccount(
        String email,
        String passwordHash,
        String fullName,
        String phone,
        String membershipTier,
        Integer points,
        Instant createdAt
) {
}
