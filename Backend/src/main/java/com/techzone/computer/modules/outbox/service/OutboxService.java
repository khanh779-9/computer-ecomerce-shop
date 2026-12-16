package com.techzone.computer.modules.outbox.service;

import com.techzone.computer.common.web.CorrelationIdFilter;
import org.slf4j.MDC;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import com.techzone.computer.modules.outbox.entity.OutboxDeliveryScope;
import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OutboxService {

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public OutboxEvent enqueue(
            String eventKey,
            String aggregateType,
            String aggregateId,
            String eventType,
            Map<String, Object> payload) {
        return enqueue(
                eventKey,
                aggregateType,
                aggregateId,
                eventType,
                OutboxDeliveryScope.INTERNAL,
                1,
                null,
                payload
        );
    }

    /**
     * Enqueues an event for another service. The row is committed in the same
     * transaction as the source aggregate change; RabbitMQ delivery happens
     * later through the EXTERNAL delivery scope.
     */
    @Transactional
    public OutboxEvent enqueueExternal(
            String eventKey,
            String aggregateType,
            String aggregateId,
            String eventType,
            int eventVersion,
            String routingKey,
            Map<String, Object> payload) {
        if (eventVersion <= 0) {
            throw new IllegalArgumentException("Event version phải lớn hơn 0");
        }
        if (routingKey == null || routingKey.isBlank()) {
            throw new IllegalArgumentException("External event không được để trống routing key");
        }
        return enqueue(
                eventKey,
                aggregateType,
                aggregateId,
                eventType,
                OutboxDeliveryScope.EXTERNAL,
                eventVersion,
                routingKey,
                payload
        );
    }

    private OutboxEvent enqueue(
            String eventKey,
            String aggregateType,
            String aggregateId,
            String eventType,
            OutboxDeliveryScope deliveryScope,
            int eventVersion,
            String routingKey,
            Map<String, Object> payload) {
        Instant now = Instant.now();
        Map<String, Object> safePayload = payload == null
                ? new HashMap<>()
                : new HashMap<>(payload);
        String payloadHash = PayloadCanonicalizer.sha256(safePayload);
        outboxEventRepository.insertIfAbsent(
                eventKey,
                aggregateType,
                aggregateId,
                eventType,
                deliveryScope.name(),
                eventVersion,
                routingKey,
                payloadHash,
                serialize(safePayload),
                now,
                now,
                MDC.get(CorrelationIdFilter.MDC_KEY)
        );
        OutboxEvent event = outboxEventRepository.findByEventKey(eventKey)
                .orElseThrow(() -> new IllegalStateException(
                        "Không tìm thấy outbox event sau khi enqueue: " + eventKey));

        // ON CONFLICT DO NOTHING protects against duplicates, but it must not
        // silently hide two different business events sharing one key.
        if (!eventType.equals(event.getEventType())
                || event.getDeliveryScope() != deliveryScope
                || !Integer.valueOf(eventVersion).equals(event.getEventVersion())
                || !java.util.Objects.equals(routingKey, event.getRoutingKey())
                || (deliveryScope == OutboxDeliveryScope.EXTERNAL
                    && !java.util.Objects.equals(payloadHash, event.getPayloadHash()))
                || !canonicalPayload(safePayload).equals(canonicalPayload(event.getPayload()))) {
            throw new IllegalStateException(
                    "Outbox event key đã tồn tại với nội dung khác nhau: " + eventKey);
        }
        return event;
    }

    private String serialize(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Không thể serialize outbox event payload", e);
        }
    }

    private String canonicalPayload(Map<String, Object> payload) {
        return PayloadCanonicalizer.canonicalize(payload == null ? Map.of() : payload);
    }
}
