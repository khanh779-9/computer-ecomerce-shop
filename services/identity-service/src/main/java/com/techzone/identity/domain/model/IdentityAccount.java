package com.techzone.identity.domain.model;

import java.time.Instant;

/** Identity-owned account model for internal users and customers. */
public record IdentityAccount(
        Long id,
        String email,
        String passwordHash,
        String fullName,
        String phone,
        String membershipTier,
        Integer points,
        String avatar,
        String role,
        String status,
        Instant lastLoginAt,
        Instant createdAt,
        AccountType type
) {
    public IdentityAccount withLastLoginAt(Instant lastLogin) {
        return new IdentityAccount(
                id,
                email,
                passwordHash,
                fullName,
                phone,
                membershipTier,
                points,
                avatar,
                role,
                status,
                lastLogin,
                createdAt,
                type
        );
    }
}
