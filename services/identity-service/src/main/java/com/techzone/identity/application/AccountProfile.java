package com.techzone.identity.application;

import java.time.Instant;

public record AccountProfile(
        Long id,
        String email,
        String fullName,
        String phone,
        String membershipTier,
        Integer points,
        String avatar,
        String role,
        String status,
        Instant lastLoginAt,
        Instant createdAt
) {
}
