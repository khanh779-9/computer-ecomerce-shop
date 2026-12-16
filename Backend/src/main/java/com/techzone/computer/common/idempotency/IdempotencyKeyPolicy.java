package com.techzone.computer.common.idempotency;

import java.util.regex.Pattern;

/**
 * Shared validation for client-generated idempotency keys. Keys are treated
 * as opaque identifiers and must be safe to persist and compare exactly.
 */
public final class IdempotencyKeyPolicy {

    private static final Pattern SAFE_KEY = Pattern.compile("[A-Za-z0-9._:-]{16,128}");

    private IdempotencyKeyPolicy() {
    }

    public static String normalize(String value, String subject) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Thiếu Idempotency-Key cho " + subject);
        }
        String normalized = value.trim();
        if (normalized.length() < 16 || normalized.length() > 128) {
            throw new IllegalArgumentException(
                    "Idempotency-Key phải dài từ 16 đến 128 ký tự");
        }
        if (!SAFE_KEY.matcher(normalized).matches()) {
            throw new IllegalArgumentException(
                    "Idempotency-Key chỉ được chứa chữ, số và các ký tự . _ : -");
        }
        return normalized;
    }
}
