package com.techzone.computer.common.idempotency;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IdempotencyKeyPolicyTest {

    @Test
    void acceptsSafeKeyAndTrimsOuterWhitespace() {
        assertEquals(
                "checkout-1234567890",
                IdempotencyKeyPolicy.normalize("  checkout-1234567890  ", "checkout")
        );
    }

    @Test
    void rejectsShortKey() {
        assertThrows(
                IllegalArgumentException.class,
                () -> IdempotencyKeyPolicy.normalize("short-key", "checkout")
        );
    }

    @Test
    void rejectsUnsafeCharacters() {
        assertThrows(
                IllegalArgumentException.class,
                () -> IdempotencyKeyPolicy.normalize("checkout key with spaces", "checkout")
        );
    }
}
