package com.techzone.identity.application;

public record AuthResult(
        String token,
        AccountProfile profile
) {
}
