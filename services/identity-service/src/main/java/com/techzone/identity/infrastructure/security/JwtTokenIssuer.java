package com.techzone.identity.infrastructure.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.techzone.identity.domain.port.TokenIssuer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

@Component
public class JwtTokenIssuer implements TokenIssuer {

    private static final long TOKEN_TTL_HOURS = 24;

    private final JwtEncoder encoder;
    private final String issuer;

    public JwtTokenIssuer(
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
        String normalized = secret.toLowerCase(Locale.ROOT);
        if (normalized.contains("change-me")
                || normalized.contains("dev-secret")
                || normalized.contains("replace-with")
                || normalized.contains("placeholder")) {
            throw new IllegalStateException("JWT_SECRET vẫn đang dùng giá trị mẫu");
        }
    }

    @Override
    public String issue(Long accountId, String email, String role, String scope) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(now.plus(TOKEN_TTL_HOURS, ChronoUnit.HOURS))
                .subject(String.valueOf(accountId))
                .claim("email", email)
                .claim("role", role)
                .claim("scope", scope)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
