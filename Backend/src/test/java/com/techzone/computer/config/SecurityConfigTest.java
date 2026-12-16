package com.techzone.computer.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(MockitoExtension.class)
class SecurityConfigTest {

    private static final String SECRET = "test-secret-with-at-least-32-characters";
    private static final String ISSUER = "techzone-computer";

    @Mock
    private RedisRateLimitingFilter rateLimitingFilter;

    private SecurityConfig securityConfig;

    @BeforeEach
    void setUp() {
        securityConfig = new SecurityConfig(rateLimitingFilter);
    }

    @Test
    void tokenServiceRejectsSampleSecretInEveryProfile() {
        assertThrows(
                IllegalStateException.class,
                () -> new com.techzone.computer.common.security.TokenService(
                        "replace-with-a-random-secret-of-at-least-32-characters",
                        ISSUER
                )
        );
    }

    @Test
    void decoderAcceptsTokenFromConfiguredIssuer() {
        JwtDecoder decoder = securityConfig.jwtDecoder(SECRET, ISSUER);
        var token = new com.techzone.computer.common.security.TokenService(SECRET, ISSUER)
                .issue(7L, "customer@example.com", "CUSTOMER");

        var jwt = decoder.decode(token);

        assertEquals("7", jwt.getSubject());
    }

    @Test
    void decoderAcceptsTokenFromCustomConfiguredIssuer() {
        String customIssuer = "techzone-test-issuer";
        JwtDecoder decoder = securityConfig.jwtDecoder(SECRET, customIssuer);
        var token = new com.techzone.computer.common.security.TokenService(SECRET, customIssuer)
                .issue(8L, "customer@example.com", "CUSTOMER");

        var jwt = decoder.decode(token);

        assertEquals("8", jwt.getSubject());
    }

    @Test
    void decoderRejectsTokenFromAnotherIssuer() {
        JwtDecoder decoder = securityConfig.jwtDecoder(SECRET, ISSUER);
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(
                new ImmutableSecret<>(SECRET.getBytes(StandardCharsets.UTF_8)));
        Instant now = Instant.now();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder()
                        .issuer("another-service")
                        .subject("7")
                        .issuedAt(now)
                        .expiresAt(now.plus(5, ChronoUnit.MINUTES))
                        .build()
        )).getTokenValue();

        assertThrows(JwtValidationException.class, () -> decoder.decode(token));
    }
}
