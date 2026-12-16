package com.techzone.computer.common.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class TokenService {

    public static final String SCOPE_INTERNAL = "internal";
    public static final String SCOPE_EXTERNAL = "external";

    private static final long TOKEN_TTL_HOURS = 24;

    private final JwtEncoder encoder;
    private final String issuer;

    public TokenService(
            @Value("${JWT_SECRET}") String secret,
            @Value("${JWT_ISSUER:techzone-computer}") String issuer
    ) {
        validateSecret(secret);
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secret.getBytes(StandardCharsets.UTF_8)));
        this.issuer = issuer;
    }

    private void validateSecret(String secret) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("JWT_SECRET phải dài tối thiểu 32 ký tự");
        }
        String normalized = secret.toLowerCase(java.util.Locale.ROOT);
        if (normalized.contains("change-me")
                || normalized.contains("dev-secret")
                || normalized.contains("replace-with")
                || normalized.contains("placeholder")) {
            throw new IllegalStateException("JWT_SECRET vẫn đang dùng giá trị mẫu");
        }
    }

    public String issue(Long userId, String email, String role) {
        return issue(userId, email, role, SCOPE_EXTERNAL);
    }

    public String issue(Long userId, String email, String role, String scope) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(now.plus(TOKEN_TTL_HOURS, ChronoUnit.HOURS))
                .subject(String.valueOf(userId))
                .claim("email", email)
                .claim("role", role)
                .claim("scope", scope)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
