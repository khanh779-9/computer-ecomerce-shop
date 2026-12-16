package com.techzone.catalog.support;

import com.techzone.catalog.domain.model.CatalogProductChangedEvent;
import com.techzone.catalog.domain.model.CatalogProductSnapshot;
import com.techzone.catalog.infrastructure.messaging.CatalogPayloadCanonicalizer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Shared deterministic event fixture for contract and projection tests. */
public final class CatalogEventFixture {

    public static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");

    private CatalogEventFixture() {
    }

    public static CatalogProductChangedEvent event(
            ObjectMapper objectMapper,
            Long productId,
            String eventId,
            long version,
            String name,
            String operation
    ) {
        return event(
                objectMapper,
                productId,
                eventId,
                version,
                name,
                operation,
                "{}",
                true
        );
    }

    public static CatalogProductChangedEvent event(
            ObjectMapper objectMapper,
            Long productId,
            String eventId,
            long version,
            String name,
            String operation,
            String specifications,
            boolean active
    ) {
        Instant updatedAt = CREATED_AT.plusSeconds(version);
        Map<String, Object> payload = payload(
                productId,
                version,
                name,
                operation,
                specifications,
                active,
                updatedAt
        );
        JsonNode payloadNode = objectMapper.valueToTree(payload);
        String canonicalPayload = CatalogPayloadCanonicalizer.canonicalize(payloadNode);
        String payloadHash = CatalogPayloadCanonicalizer.sha256(canonicalPayload);

        CatalogProductSnapshot product = new CatalogProductSnapshot(
                productId,
                "SKU-" + productId,
                name,
                "TechZone",
                "Laptop",
                100000L,
                120000L,
                5.0d,
                2,
                3,
                7,
                "laptop",
                "#fff",
                "/images/products/laptop.svg",
                "Description",
                CREATED_AT,
                updatedAt,
                null,
                8L,
                null,
                specifications,
                12,
                active,
                null,
                version
        );

        return new CatalogProductChangedEvent(
                eventId,
                "catalog.product.changed",
                1,
                updatedAt,
                "Product",
                productId.toString(),
                "test-correlation-id",
                payloadHash,
                canonicalPayload,
                operation,
                product
        );
    }

    public static String envelopeJson(
            ObjectMapper objectMapper,
            CatalogProductChangedEvent event
    ) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", event.eventId());
        envelope.put("eventType", event.eventType());
        envelope.put("eventVersion", event.eventVersion());
        envelope.put("occurredAt", event.occurredAt().toString());
        envelope.put("aggregateType", event.aggregateType());
        envelope.put("aggregateId", event.aggregateId());
        envelope.put("correlationId", event.correlationId());
        envelope.put("payloadHash", event.payloadHash());
        envelope.put("payload", objectMapper.readTree(event.canonicalPayload()));
        return objectMapper.writeValueAsString(envelope);
    }

    private static Map<String, Object> payload(
            Long productId,
            long version,
            String name,
            String operation,
            String specifications,
            boolean active,
            Instant updatedAt
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("operation", operation);
        payload.put("productId", productId);
        payload.put("sku", "SKU-" + productId);
        payload.put("name", name);
        payload.put("brand", "TechZone");
        payload.put("category", "Laptop");
        payload.put("price", 100000L);
        payload.put("oldPrice", 120000L);
        payload.put("rating", 5.0d);
        payload.put("reviewCount", 2);
        payload.put("sold", 3);
        payload.put("stock", 7);
        payload.put("art", "laptop");
        payload.put("tint", "#fff");
        payload.put("imageUrl", "/images/products/laptop.svg");
        payload.put("description", "Description");
        payload.put("createdAt", CREATED_AT.toString());
        payload.put("updatedAt", updatedAt.toString());
        payload.put("brandId", null);
        payload.put("categoryId", 8L);
        payload.put("manufacturerId", null);
        payload.put("specifications", specifications);
        payload.put("warrantyMonths", 12);
        payload.put("active", active);
        payload.put("publishedAt", null);
        payload.put("catalogVersion", version);
        return payload;
    }
}
