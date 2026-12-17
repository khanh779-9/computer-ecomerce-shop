package com.techzone.identity.interfaces.rest.dto;

import com.techzone.identity.application.AuthResult;

public record AuthResponse(
        String token,
        IdentityUserResponse user
) {
    public static AuthResponse from(AuthResult result) {
        return new AuthResponse(result.token(), IdentityUserResponse.from(result.profile()));
    }
}
