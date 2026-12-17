package com.techzone.identity.interfaces.rest.dto;

import com.techzone.identity.application.AccountProfile;

import java.time.Instant;

/** Versioned HTTP representation of an account, matching the monolith UserDto shape. */
public record IdentityUserResponse(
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
    public static IdentityUserResponse from(AccountProfile profile) {
        return new IdentityUserResponse(
                profile.id(),
                profile.email(),
                profile.fullName(),
                profile.phone(),
                profile.membershipTier(),
                profile.points(),
                profile.avatar(),
                profile.role(),
                profile.status(),
                profile.lastLoginAt(),
                profile.createdAt()
        );
    }
}
