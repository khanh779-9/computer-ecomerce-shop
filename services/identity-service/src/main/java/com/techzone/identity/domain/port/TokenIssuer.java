package com.techzone.identity.domain.port;

public interface TokenIssuer {

    String issue(Long accountId, String email, String role, String scope);
}
