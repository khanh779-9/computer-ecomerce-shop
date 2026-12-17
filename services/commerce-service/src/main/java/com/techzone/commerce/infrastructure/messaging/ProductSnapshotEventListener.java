package com.techzone.commerce.infrastructure.messaging;

import com.techzone.commerce.domain.model.CatalogProductSnapshot;
import com.techzone.commerce.domain.repository.ProductSnapshotRepository;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;

/** Keeps the local product snapshot in sync with catalog.product.changed events. */
@Component
@ConditionalOnProperty(
        prefix = "techzone.messaging.product-snapshot",
        name = "enabled",
        havingValue = "true"
)
public class ProductSnapshotEventListener {

    private static final String EXPECTED_TYPE = "catalog.product.changed";

    private final ObjectMapper objectMapper;
    private final ProductSnapshotRepository snapshotRepository;

    public ProductSnapshotEventListener(
            ObjectMapper objectMapper,
            ProductSnapshotRepository snapshotRepository
    ) {
        this.objectMapper = objectMapper;
        this.snapshotRepository = snapshotRepository;
    }

    @RabbitListener(
            queues = "${techzone.messaging.product-snapshot.queue:commerce.product-events.v1}",
            containerFactory = "productSnapshotRabbitListenerContainerFactory"
    )
    public void consume(Message message) {
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        try {
            JsonNode envelope = objectMapper.readTree(body);
            if (envelope == null || !envelope.isObject()) {
                throw new IllegalArgumentException("Envelope sự kiện sản phẩm phải là JSON object");
            }
            if (!EXPECTED_TYPE.equals(optionalText(envelope, "eventType"))) {
                throw new IllegalArgumentException("Loại sự kiện không được hỗ trợ");
            }
            JsonNode payload = envelope.get("payload");
            if (payload == null || !payload.isObject()) {
                throw new IllegalArgumentException("Thiếu payload sản phẩm");
            }
            String operation = optionalText(payload, "operation");
            if ("DELETE".equalsIgnoreCase(operation)) {
                Long productId = requiredLong(payload, "productId");
                markInactive(productId);
                return;
            }
            Long productId = requiredLong(payload, "productId");
            CatalogProductSnapshot snapshot = new CatalogProductSnapshot(
                    productId,
                    requiredText(payload, "sku"),
                    requiredText(payload, "name"),
                    optionalText(payload, "brand"),
                    optionalText(payload, "category"),
                    requiredLong(payload, "price"),
                    optionalLong(payload, "oldPrice"),
                    optionalText(payload, "art"),
                    optionalText(payload, "tint"),
                    requiredInt(payload, "stock"),
                    requiredBoolean(payload, "active"));
            snapshotRepository.upsert(snapshot);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new AmqpRejectAndDontRequeueException(
                    "Sự kiện sản phẩm không hợp lệ: " + e.getMessage(), e);
        }
    }

    private void markInactive(Long productId) {
        CatalogProductSnapshot current = snapshotRepository.findRaw(productId).orElse(null);
        if (current != null) {
            snapshotRepository.upsert(new CatalogProductSnapshot(
                    current.productId(), current.sku(), current.name(), current.brand(),
                    current.category(), current.price(), current.oldPrice(), current.art(),
                    current.tint(), current.stock(), false));
        }
    }

    private String requiredText(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || value.isMissingNode() || !value.isTextual() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Thiếu hoặc sai field: " + field);
        }
        return value.asString();
    }

    private String optionalText(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw new IllegalArgumentException("Sai field: " + field);
        }
        return value.asString();
    }

    private long requiredLong(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || !value.isIntegralNumber()) {
            throw new IllegalArgumentException("Thiếu hoặc sai field: " + field);
        }
        return value.longValue();
    }

    private Long optionalLong(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber()) {
            throw new IllegalArgumentException("Sai field: " + field);
        }
        return value.longValue();
    }

    private int requiredInt(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException("Thiếu hoặc sai field: " + field);
        }
        return value.intValue();
    }

    private boolean requiredBoolean(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || !value.isBoolean()) {
            throw new IllegalArgumentException("Thiếu hoặc sai field: " + field);
        }
        return value.booleanValue();
    }
}
