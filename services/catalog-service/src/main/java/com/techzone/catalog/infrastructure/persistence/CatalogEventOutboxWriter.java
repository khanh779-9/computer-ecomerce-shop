package com.techzone.catalog.infrastructure.persistence;

import com.techzone.catalog.domain.model.CatalogOutboxEvent;
import com.techzone.catalog.domain.repository.CatalogEventOutboxRepository;
import com.techzone.catalog.infrastructure.messaging.CatalogPayloadCanonicalizer;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builds the same versioned catalog.product.changed envelope and payload hash
 * as the monolith publisher and stores it in the transactional outbox.
 */
@Component
public class CatalogEventOutboxWriter {

    public static final String EVENT_TYPE = "catalog.product.changed";
    public static final String ROUTING_KEY = "catalog.product.changed";
    public static final int EVENT_VERSION = 1;

    private final ObjectMapper objectMapper;
    private final CatalogEventOutboxRepository outboxRepository;

    public CatalogEventOutboxWriter(
            ObjectMapper objectMapper,
            CatalogEventOutboxRepository outboxRepository
    ) {
        this.objectMapper = objectMapper;
        this.outboxRepository = outboxRepository;
    }

    public CatalogOutboxEvent enqueueProduct(CatalogProductEntity product, String operation) {
        if (product == null || product.getId() == null) {
            throw new IllegalArgumentException("Product event yêu cầu product đã được lưu");
        }
        long version = product.getCatalogVersion() == null ? 0L : product.getCatalogVersion();
        if (version <= 0) {
            throw new IllegalStateException(
                    "Product event yêu cầu catalogVersion > 0 cho product " + product.getId());
        }

        String eventId = "catalog-product-" + product.getId() + "-v" + version;
        Instant occurredAt = Instant.now();
        String normalizedOperation = operation == null || operation.isBlank()
                ? "UPSERT"
                : operation;

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("operation", normalizedOperation);
        payload.put("productId", product.getId());
        payload.put("sku", product.getSku());
        payload.put("name", product.getName());
        payload.put("brand", product.getBrand());
        payload.put("category", product.getCategory());
        payload.put("price", product.getPrice());
        payload.put("oldPrice", product.getOldPrice());
        payload.put("rating", product.getRating() == null ? 5.0d : product.getRating());
        payload.put("reviewCount", product.getReviewCount() == null ? 0 : product.getReviewCount());
        payload.put("sold", product.getSold() == null ? 0 : product.getSold());
        payload.put("stock", product.getStock() == null ? 0 : product.getStock());
        payload.put("art", product.getArt());
        payload.put("tint", product.getTint());
        payload.put("imageUrl", imageUrl(product));
        payload.put("description", product.getDescription());
        payload.put("createdAt", product.getCreatedAt() == null ? null : product.getCreatedAt().toString());
        payload.put("updatedAt", product.getUpdatedAt() == null ? null : product.getUpdatedAt().toString());
        payload.put("brandId", product.getBrandId());
        payload.put("categoryId", product.getCategoryId());
        payload.put("manufacturerId", product.getManufacturerId());
        payload.put("specifications", specifications(product));
        payload.put("warrantyMonths", product.getWarrantyMonths() == null ? 12 : product.getWarrantyMonths());
        payload.put("active", Boolean.TRUE.equals(product.getActive()));
        payload.put("publishedAt", product.getPublishedAt() == null ? null : product.getPublishedAt().toString());
        payload.put("catalogVersion", version);

        JsonNode payloadNode = objectMapper.valueToTree(payload);
        String canonicalPayload = CatalogPayloadCanonicalizer.canonicalize(payloadNode);
        String payloadHash = CatalogPayloadCanonicalizer.sha256(canonicalPayload);

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", EVENT_TYPE);
        envelope.put("eventVersion", EVENT_VERSION);
        envelope.put("occurredAt", occurredAt.toString());
        envelope.put("aggregateType", "Product");
        envelope.put("aggregateId", product.getId().toString());
        envelope.put("correlationId", MDC.get("correlationId"));
        envelope.put("payloadHash", payloadHash);
        envelope.put("payload", objectMapper.readTree(canonicalPayload));
        String envelopeJson = objectMapper.writeValueAsString(envelope);

        CatalogOutboxEvent event = new CatalogOutboxEvent(
                eventId,
                EVENT_TYPE,
                EVENT_VERSION,
                "Product",
                product.getId().toString(),
                ROUTING_KEY,
                payloadHash,
                envelopeJson
        );
        outboxRepository.enqueue(event);
        product.setLastEventId(eventId);
        product.setLastEventType(EVENT_TYPE);
        product.setLastPayloadHash(payloadHash);
        return event;
    }

    private String imageUrl(CatalogProductEntity product) {
        String candidate = product.getImageUrl();
        if (candidate == null || candidate.isBlank()) {
            String art = product.getArt() != null ? product.getArt() : "laptop";
            return art.startsWith("/") || art.startsWith("http")
                    ? art
                    : "/images/products/" + art + ".svg";
        }
        return candidate;
    }

    private String specifications(CatalogProductEntity product) {
        String value = product.getSpecifications();
        return value == null || value.isBlank() ? "{}" : value;
    }
}
