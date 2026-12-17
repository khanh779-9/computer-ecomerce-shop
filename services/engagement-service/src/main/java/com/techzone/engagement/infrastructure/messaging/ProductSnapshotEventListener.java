package com.techzone.engagement.infrastructure.messaging;

import com.techzone.engagement.domain.model.ProductSnapshot;
import com.techzone.engagement.domain.repository.SnapshotRepository;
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
    private final SnapshotRepository snapshots;

    public ProductSnapshotEventListener(ObjectMapper objectMapper, SnapshotRepository snapshots) {
        this.objectMapper = objectMapper;
        this.snapshots = snapshots;
    }

    @RabbitListener(
            queues = "${techzone.messaging.product-snapshot.queue:engagement.product-events.v1}",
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
            Long productId = requiredLong(payload, "productId");
            boolean delete = "DELETE".equalsIgnoreCase(optionalText(payload, "operation"));
            if (delete) {
                ProductSnapshot current = snapshots.findProduct(productId).orElse(null);
                if (current != null) {
                    snapshots.upsertProduct(new ProductSnapshot(
                            current.id(), current.sku(), current.name(), current.brand(),
                            current.category(), current.price(), current.oldPrice(), current.rating(),
                            current.reviewCount(), current.sold(), current.stock(), current.art(),
                            current.tint(), current.imageUrl(), current.description(), false));
                }
                return;
            }
            ProductSnapshot snapshot = new ProductSnapshot(
                    productId,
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
                    requiredBoolean(payload, "active"));
            snapshots.upsertProduct(snapshot);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new AmqpRejectAndDontRequeueException(
                    "Sự kiện sản phẩm không hợp lệ: " + e.getMessage(), e);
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

    private double requiredDouble(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || !value.isNumber()) {
            throw new IllegalArgumentException("Thiếu hoặc sai field: " + field);
        }
        return value.doubleValue();
    }

    private boolean requiredBoolean(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || !value.isBoolean()) {
            throw new IllegalArgumentException("Thiếu hoặc sai field: " + field);
        }
        return value.booleanValue();
    }
}
