package com.techzone.computer.modules.outbox;

import com.techzone.computer.modules.outbox.entity.OutboxDeliveryScope;
import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.messaging.RabbitOutboxEventPublisher;
import com.techzone.computer.modules.outbox.service.PayloadCanonicalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RabbitOutboxEventPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    private RabbitOutboxEventPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new RabbitOutboxEventPublisher(
                rabbitTemplate,
                new ObjectMapper(),
                "techzone.events",
                1000
        );
    }

    @Test
    void publisherAckPublishesVersionedEnvelopeWithStablePayloadHash() {
        OutboxEvent event = event();
        doAnswer(invocation -> {
            CorrelationData correlationData = invocation.getArgument(4);
            correlationData.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(
                eq("techzone.events"),
                eq("catalog.product.changed"),
                any(),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));

        publisher.publish(event);

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(rabbitTemplate).convertAndSend(
                eq("techzone.events"),
                eq("catalog.product.changed"),
                json.capture(),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));
        assertTrue(json.getValue().contains("\"eventId\":\"catalog-product-42-v1\""));
        assertTrue(json.getValue().contains(
                "\"payloadHash\":\"" + event.getPayloadHash() + "\""));
    }

    @Test
    void mandatoryReturnIsTreatedAsFailureEvenWhenBrokerAcknowledges() {
        OutboxEvent event = event();
        doAnswer(invocation -> {
            CorrelationData correlationData = invocation.getArgument(4);
            correlationData.setReturned(new ReturnedMessage(
                    new Message("returned".getBytes(StandardCharsets.UTF_8)),
                    312,
                    "NO_ROUTE",
                    "techzone.events",
                    "catalog.product.changed"));
            correlationData.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(
                eq("techzone.events"),
                eq("catalog.product.changed"),
                any(),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));

        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> publisher.publish(event)
        );
        assertTrue(error.getMessage().contains("không có route"));
    }

    @Test
    void brokerNackIsNotPublishedAndFailsTheOutboxAttempt() {
        OutboxEvent event = event();
        doAnswer(invocation -> {
            CorrelationData correlationData = invocation.getArgument(4);
            correlationData.getFuture().complete(
                    new CorrelationData.Confirm(false, "exchange unavailable"));
            return null;
        }).when(rabbitTemplate).convertAndSend(
                eq("techzone.events"),
                eq("catalog.product.changed"),
                any(),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));

        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> publisher.publish(event)
        );
        assertTrue(error.getMessage().contains("nack"));
    }

    private OutboxEvent event() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("productId", 42L);
        payload.put("catalogVersion", 1L);
        payload.put("name", null);

        OutboxEvent event = new OutboxEvent();
        event.setId(1L);
        event.setEventKey("catalog-product-42-v1");
        event.setEventType("catalog.product.changed");
        event.setDeliveryScope(OutboxDeliveryScope.EXTERNAL);
        event.setEventVersion(1);
        event.setRoutingKey("catalog.product.changed");
        event.setPayload(payload);
        event.setPayloadHash(PayloadCanonicalizer.sha256(payload));
        event.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        return event;
    }
}
