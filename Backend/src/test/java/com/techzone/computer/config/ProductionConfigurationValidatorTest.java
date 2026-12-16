package com.techzone.computer.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductionConfigurationValidatorTest {

    private static final String STRONG_SECRET = "prod-only-random-jwt-secret-2026-with-32-chars";

    @Test
    void acceptsExplicitSecureProductionConfiguration() {
        ProductionConfigurationValidator validator = validator(
                STRONG_SECRET,
                "https://shop.example.com",
                "^$"
        );

        assertDoesNotThrow(validator::validate);
    }

    @Test
    void rejectsKnownSecretPlaceholder() {
        ProductionConfigurationValidator validator = validator(
                "replace-with-a-random-secret-of-at-least-32-characters",
                "https://shop.example.com",
                "^$"
        );

        assertThrows(IllegalStateException.class, validator::validate);
    }

    @Test
    void rejectsNonHttpsBrowserOrigin() {
        ProductionConfigurationValidator validator = validator(
                STRONG_SECRET,
                "http://shop.example.com",
                "^$"
        );

        assertThrows(IllegalStateException.class, validator::validate);
    }

    @Test
    void requiresExplicitTrustedProxyDecision() {
        ProductionConfigurationValidator validator = validator(
                STRONG_SECRET,
                "https://shop.example.com",
                ""
        );

        assertThrows(IllegalStateException.class, validator::validate);
    }

    private ProductionConfigurationValidator validator(
            String jwtSecret,
            String allowedOrigin,
            String trustedProxyRegex
    ) {
        return new ProductionConfigurationValidator(
                jwtSecret,
                "techzone-computer",
                "strong-production-db-password",
                "TESTTMN",
                "strong-production-vnpay-secret",
                "https://shop.example.com/checkout",
                allowedOrigin,
                true,
                trustedProxyRegex
        );
    }
}
