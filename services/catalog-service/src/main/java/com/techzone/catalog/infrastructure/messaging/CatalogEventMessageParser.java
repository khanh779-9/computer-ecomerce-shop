package com.techzone.catalog.infrastructure.messaging;

import com.techzone.catalog.domain.exception.CatalogEventValidationException;
import com.techzone.catalog.domain.model.CatalogProductChangedEvent;
import com.techzone.catalog.domain.model.CatalogProductSnapshot;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.format.DateTimeParseException;

/** Parses the versioned RabbitMQ envelope into a domain event. */
@Component
public class CatalogEventMessageParser {

    private final ObjectMapper objectMapper;
    private final CatalogPayloadCanonicalizer canonicalizer;

    public CatalogEventMessageParser(
            ObjectMapper objectMapper,
            CatalogPayloadCanonicalizer canonicalizer
    ) {
        this.objectMapper = objectMapper;
        this.canonicalizer = canonicalizer;
    }

    public CatalogProductChangedEvent parse(String body) {
        String eventId = null;
        String eventType = null;
        String payloadHash = null;
        String correlationId = null;
        try {
            if (body == null || body.isBlank()) {
                throw new IllegalArgumentException("Catalog event body không được để trống");
            }
            JsonNode envelope = objectMapper.readTree(body);
            if (envelope == null || !envelope.isObject()) {
                throw new IllegalArgumentException("Catalog event envelope phải là JSON object");
            }

            eventId = requiredText(envelope, "eventId");
            eventType = requiredText(envelope, "eventType");
            payloadHash = requiredText(envelope, "payloadHash");
            correlationId = optionalText(envelope, "correlationId");
            if (eventId.length() > 160) {
                throw new IllegalArgumentException("Catalog eventId vượt quá 160 ký tự");
            }
            if (eventType.length() > 100) {
                throw new IllegalArgumentException("Catalog eventType vượt quá 100 ký tự");
            }
            if (!payloadHash.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Catalog payload hash không hợp lệ");
            }
            if (correlationId != null && correlationId.length() > 128) {
                throw new IllegalArgumentException("Catalog correlationId vượt quá 128 ký tự");
            }
            int eventVersion = requiredInt(envelope, "eventVersion");
            Instant occurredAt = requiredInstant(envelope, "occurredAt");
            String aggregateType = requiredText(envelope, "aggregateType");
            String aggregateId = requiredText(envelope, "aggregateId");
            JsonNode payload = requiredNode(envelope, "payload");
            if (!payload.isObject()) {
                throw new IllegalArgumentException("Catalog payload phải là JSON object");
            }

            String canonicalPayload = canonicalizer.canonicalize(payload);
            String computedHash = canonicalizer.sha256(canonicalPayload);
            if (!computedHash.equals(payloadHash)) {
                throw new IllegalArgumentException(
                        "Catalog payload hash không khớp với nội dung payload");
            }

            String operation = requiredText(payload, "operation").toUpperCase();
            CatalogProductSnapshot product = new CatalogProductSnapshot(
                    requiredLong(payload, "productId"),
                    requiredText(payload, "sku"),
                    requiredText(payload, "name"),
                    optionalText(payload, "brand"),
                    optionalText(payload, "category"),
                    requiredLong(payload, "price"),
                    optionalLong(payload, "oldPrice"),
                    requiredDouble(payload, "rating"),
                    requiredInt(payload, "reviewCount"),
                    requiredInt(payload, "sold"),
                    requiredInt(payload, "stock"),
                    optionalText(payload, "art"),
                    optionalText(payload, "tint"),
                    optionalText(payload, "imageUrl"),
                    optionalText(payload, "description"),
                    requiredInstant(payload, "createdAt"),
                    requiredInstant(payload, "updatedAt"),
                    optionalLong(payload, "brandId"),
                    optionalLong(payload, "categoryId"),
                    optionalLong(payload, "manufacturerId"),
                    optionalText(payload, "specifications"),
                    requiredInt(payload, "warrantyMonths"),
                    requiredBoolean(payload, "active"),
                    optionalInstant(payload, "publishedAt"),
                    requiredLong(payload, "catalogVersion")
            );

            return new CatalogProductChangedEvent(
                    eventId,
                    eventType,
                    eventVersion,
                    occurredAt,
                    aggregateType,
                    aggregateId,
                    correlationId,
                    payloadHash,
                    canonicalPayload,
                    operation,
                    product
            );
        } catch (CatalogEventValidationException e) {
            throw e;
        } catch (JacksonException | DateTimeParseException | IllegalArgumentException e) {
            throw new CatalogEventValidationException(
                    eventId,
                    eventType,
                    payloadHash,
                    correlationId,
                    e.getMessage()
            );
        }
    }

    private JsonNode requiredNode(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || value.isMissingNode()) {
            throw new IllegalArgumentException("Catalog event thiếu field: " + field);
        }
        return value;
    }

    private String requiredText(JsonNode root, String field) {
        JsonNode value = requiredNode(root, field);
        if (!value.isTextual() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Catalog field không hợp lệ: " + field);
        }
        return value.asString();
    }

    private String optionalText(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw new IllegalArgumentException("Catalog field không hợp lệ: " + field);
        }
        return value.asString();
    }

    private int requiredInt(JsonNode root, String field) {
        JsonNode value = requiredNode(root, field);
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException("Catalog field không hợp lệ: " + field);
        }
        return value.intValue();
    }

    private long requiredLong(JsonNode root, String field) {
        JsonNode value = requiredNode(root, field);
        if (!value.isIntegralNumber()) {
            throw new IllegalArgumentException("Catalog field không hợp lệ: " + field);
        }
        return value.longValue();
    }

    private Long optionalLong(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber()) {
            throw new IllegalArgumentException("Catalog field không hợp lệ: " + field);
        }
        return value.longValue();
    }

    private double requiredDouble(JsonNode root, String field) {
        JsonNode value = requiredNode(root, field);
        if (!value.isNumber()) {
            throw new IllegalArgumentException("Catalog field không hợp lệ: " + field);
        }
        return value.doubleValue();
    }

    private boolean requiredBoolean(JsonNode root, String field) {
        JsonNode value = requiredNode(root, field);
        if (!value.isBoolean()) {
            throw new IllegalArgumentException("Catalog field không hợp lệ: " + field);
        }
        return value.booleanValue();
    }

    private Instant requiredInstant(JsonNode root, String field) {
        return Instant.parse(requiredText(root, field));
    }

    private Instant optionalInstant(JsonNode root, String field) {
        String value = optionalText(root, field);
        return value == null ? null : Instant.parse(value);
    }
}
