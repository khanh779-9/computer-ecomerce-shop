package com.techzone.computer.modules.outbox.service;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Produces a deterministic JSON-like representation for semantic payload
 * hashing. Map keys are sorted recursively and JSON numbers are normalized so
 * the producer and consumer calculate the same digest after JSONB round trips.
 */
public final class PayloadCanonicalizer {

    private PayloadCanonicalizer() {
    }

    public static String canonicalize(Object value) {
        StringBuilder output = new StringBuilder();
        append(value, output);
        return output.toString();
    }

    public static String sha256(Object value) {
        return sha256Text(canonicalize(value));
    }

    public static String sha256Text(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 không khả dụng", e);
        }
    }

    private static void append(Object value, StringBuilder output) {
        if (value == null) {
            output.append("null");
            return;
        }
        if (value instanceof String string) {
            appendString(string, output);
            return;
        }
        if (value instanceof Character character) {
            appendString(character.toString(), output);
            return;
        }
        if (value instanceof Boolean bool) {
            output.append(bool);
            return;
        }
        if (value instanceof Number number) {
            output.append(canonicalNumber(number));
            return;
        }
        if (value instanceof Map<?, ?> map) {
            appendMap(map, output);
            return;
        }
        if (value instanceof Iterable<?> iterable) {
            appendIterable(iterable, output);
            return;
        }
        if (value.getClass().isArray()) {
            appendArray(value, output);
            return;
        }
        throw new IllegalArgumentException(
                "Payload không hỗ trợ kiểu dữ liệu: " + value.getClass().getName());
    }

    private static void appendMap(Map<?, ?> map, StringBuilder output) {
        List<Map.Entry<String, Object>> entries = new ArrayList<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw new IllegalArgumentException("Payload map key phải là String");
            }
            entries.add(new AbstractMap.SimpleImmutableEntry<>(key, entry.getValue()));
        }
        entries.sort(Comparator.comparing(Map.Entry::getKey));

        output.append('{');
        boolean first = true;
        for (Map.Entry<String, Object> entry : entries) {
            if (!first) {
                output.append(',');
            }
            first = false;
            appendString(entry.getKey(), output);
            output.append(':');
            append(entry.getValue(), output);
        }
        output.append('}');
    }

    private static void appendIterable(Iterable<?> iterable, StringBuilder output) {
        output.append('[');
        boolean first = true;
        for (Object value : iterable) {
            if (!first) {
                output.append(',');
            }
            first = false;
            append(value, output);
        }
        output.append(']');
    }

    private static void appendArray(Object array, StringBuilder output) {
        output.append('[');
        int length = Array.getLength(array);
        for (int index = 0; index < length; index++) {
            if (index > 0) {
                output.append(',');
            }
            append(Array.get(array, index), output);
        }
        output.append(']');
    }

    private static String canonicalNumber(Number number) {
        BigDecimal decimal;
        if (number instanceof BigDecimal bigDecimal) {
            decimal = bigDecimal;
        } else if (number instanceof BigInteger bigInteger) {
            decimal = new BigDecimal(bigInteger);
        } else if (number instanceof Double || number instanceof Float) {
            double value = number.doubleValue();
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("Payload number không hữu hạn");
            }
            decimal = BigDecimal.valueOf(value);
        } else {
            decimal = BigDecimal.valueOf(number.longValue());
        }

        BigDecimal normalized = decimal.stripTrailingZeros();
        if (normalized.scale() < 0) {
            normalized = normalized.setScale(0);
        }
        return normalized.toPlainString();
    }

    private static void appendString(String value, StringBuilder output) {
        output.append('"');
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> output.append("\\\"");
                case '\\' -> output.append("\\\\");
                case '\b' -> output.append("\\b");
                case '\f' -> output.append("\\f");
                case '\n' -> output.append("\\n");
                case '\r' -> output.append("\\r");
                case '\t' -> output.append("\\t");
                default -> {
                    if (character < 0x20) {
                        output.append(String.format("\\u%04x", (int) character));
                    } else {
                        output.append(character);
                    }
                }
            }
        }
        output.append('"');
    }
}
