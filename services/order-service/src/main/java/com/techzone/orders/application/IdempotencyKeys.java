package com.techzone.orders.application;

import java.util.regex.Pattern;

public final class IdempotencyKeys {

    private static final Pattern SAFE_KEY = Pattern.compile("[A-Za-z0-9._:-]{16,128}");

    private IdempotencyKeys() {
    }

    public static String normalize(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Thiếu Idempotency-Key cho checkout");
        }
        String normalized = value.trim();
        if (normalized.length() < 16 || normalized.length() > 128) {
            throw new IllegalArgumentException("Idempotency-Key phải dài từ 16 đến 128 ký tự");
        }
        if (!SAFE_KEY.matcher(normalized).matches()) {
            throw new IllegalArgumentException(
                    "Idempotency-Key chỉ được chứa chữ, số và các ký tự . _ : -");
        }
        return normalized;
    }
}
