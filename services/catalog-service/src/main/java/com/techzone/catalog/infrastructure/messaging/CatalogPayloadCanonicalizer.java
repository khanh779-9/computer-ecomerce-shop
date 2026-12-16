package com.techzone.catalog.infrastructure.messaging;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Canonicalizes the received JSON tree using the same rules as the monolith
 * producer: sorted object keys and normalized JSON numbers.
 */
@Component
public final class CatalogPayloadCanonicalizer {

    public CatalogPayloadCanonicalizer() {
    }

    public static String canonicalize(JsonNode value) {
        StringBuilder output = new StringBuilder();
        append(value, output);
        return output.toString();
    }

    public static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 không khả dụng", e);
        }
    }

    private static void append(JsonNode value, StringBuilder output) {
        if (value == null || value.isNull()) {
            output.append("null");
            return;
        }
        if (value.isObject()) {
            appendObject(value, output);
            return;
        }
        if (value.isArray()) {
            appendArray(value, output);
            return;
        }
        if (value.isTextual()) {
            appendString(value.asString(), output);
            return;
        }
        if (value.isBoolean()) {
            output.append(value.booleanValue());
            return;
        }
        if (value.isNumber()) {
            output.append(canonicalNumber(value.decimalValue()));
            return;
        }
        throw new IllegalArgumentException(
                "Payload JSON không hỗ trợ node: " + value.getNodeType());
    }

    private static void appendObject(JsonNode value, StringBuilder output) {
        List<Map.Entry<String, JsonNode>> properties = new ArrayList<>(value.properties());
        properties.sort(Comparator.comparing(Map.Entry::getKey));

        output.append('{');
        boolean first = true;
        for (Map.Entry<String, JsonNode> property : properties) {
            if (!first) {
                output.append(',');
            }
            first = false;
            appendString(property.getKey(), output);
            output.append(':');
            append(property.getValue(), output);
        }
        output.append('}');
    }

    private static void appendArray(JsonNode value, StringBuilder output) {
        output.append('[');
        boolean first = true;
        for (JsonNode item : value) {
            if (!first) {
                output.append(',');
            }
            first = false;
            append(item, output);
        }
        output.append(']');
    }

    private static String canonicalNumber(BigDecimal decimal) {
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
