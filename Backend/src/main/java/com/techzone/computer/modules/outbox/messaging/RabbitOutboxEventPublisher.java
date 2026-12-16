package com.techzone.computer.modules.outbox.messaging;

import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.service.ExternalEventPublisher;
import com.techzone.computer.modules.outbox.service.PayloadCanonicalizer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * RabbitMQ publisher for EXTERNAL outbox rows. Publisher confirms and
 * mandatory returns are both checked, so a broker ACK without a bound queue
 * is treated as a failure and retried.
 */
@Slf4j
@Component
public class RabbitOutboxEventPublisher implements ExternalEventPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final String exchange;
    private final long confirmTimeoutMs;

    public RabbitOutboxEventPublisher(
            RabbitTemplate rabbitTemplate,
            ObjectMapper objectMapper,
            @Value("${techzone.messaging.catalog-events.exchange:techzone.events}") String exchange,
            @Value("${techzone.messaging.catalog-events.confirm-timeout-ms:5000}") long confirmTimeoutMs
    ) {
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.exchange = exchange;
        this.confirmTimeoutMs = confirmTimeoutMs;
    }

    @Override
    public void publish(OutboxEvent event) {
        if (event.getRoutingKey() == null || event.getRoutingKey().isBlank()) {
            throw new IllegalArgumentException(
                    "External outbox event thiếu routing key: " + event.getEventKey());
        }

        String payloadHash = event.getPayloadHash();
        if (payloadHash == null || !payloadHash.matches("[0-9a-f]{64}")) {
            throw new IllegalStateException(
                    "External outbox event thiếu payload hash hợp lệ: " + event.getEventKey());
        }
        String computedHash = PayloadCanonicalizer.sha256(event.getPayload());
        if (!payloadHash.equals(computedHash)) {
            throw new IllegalStateException(
                    "External outbox payload đã thay đổi sau khi enqueue: " + event.getEventKey());
        }
        Map<String, Object> envelope = envelope(event, payloadHash);
        String json = serialize(envelope);
        CorrelationData correlationData = new CorrelationData(event.getEventKey());

        rabbitTemplate.convertAndSend(
                exchange,
                event.getRoutingKey(),
                json,
                message -> {
                    message.getMessageProperties().setContentType("application/json");
                    message.getMessageProperties().setMessageId(event.getEventKey());
                    message.getMessageProperties().setType(event.getEventType());
                    message.getMessageProperties().setCorrelationId(event.getCorrelationId());
                    message.getMessageProperties().setHeader("eventVersion", event.getEventVersion());
                    message.getMessageProperties().setHeader("payloadHash", payloadHash);
                    return message;
                },
                correlationData
        );

        try {
            CorrelationData.Confirm confirm = correlationData.getFuture()
                    .get(confirmTimeoutMs, TimeUnit.MILLISECONDS);
            if (!confirm.ack()) {
                throw new IllegalStateException(
                        "RabbitMQ nack event " + event.getEventKey() + ": " + confirm.reason());
            }
            if (correlationData.getReturned() != null) {
                throw new IllegalStateException(
                        "RabbitMQ trả event không có route " + event.getEventKey());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Bị gián đoạn khi chờ RabbitMQ confirm event " + event.getEventKey(), e);
        } catch (java.util.concurrent.ExecutionException
                 | java.util.concurrent.TimeoutException e) {
            throw new IllegalStateException(
                    "Không nhận được RabbitMQ confirm event " + event.getEventKey(), e);
        }

        log.debug("Published external outbox event {} to {}/{}",
                event.getEventKey(), exchange, event.getRoutingKey());
    }

    private Map<String, Object> envelope(OutboxEvent event, String payloadHash) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", event.getEventKey());
        envelope.put("eventType", event.getEventType());
        envelope.put("eventVersion", event.getEventVersion());
        envelope.put("occurredAt", event.getCreatedAt() == null
                ? Instant.now().toString()
                : event.getCreatedAt().toString());
        envelope.put("aggregateType", event.getAggregateType());
        envelope.put("aggregateId", event.getAggregateId());
        envelope.put("correlationId", event.getCorrelationId());
        envelope.put("payloadHash", payloadHash);
        envelope.put("payload", event.getPayload());
        return envelope;
    }

    private String serialize(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Không thể serialize external event", e);
        }
    }

}
