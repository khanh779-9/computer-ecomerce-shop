package com.techzone.computer.modules.outbox;

import com.techzone.computer.modules.outbox.entity.OutboxDeliveryScope;
import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import com.techzone.computer.modules.outbox.service.OutboxService;
import com.techzone.computer.modules.outbox.service.PayloadCanonicalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxServiceTest {

    @Mock
    private OutboxEventRepository repository;

    private OutboxService service;

    @BeforeEach
    void setUp() {
        service = new OutboxService(repository, new ObjectMapper());
    }

    @Test
    void externalEventStoresDeterministicPayloadHash() {
        Map<String, Object> payload = Map.of(
                "productId", 42L,
                "catalogVersion", 1L,
                "rating", 5.0d
        );
        OutboxEvent event = existingEvent(payload);
        when(repository.findByEventKey("catalog-product-42-v1"))
                .thenReturn(Optional.of(event));

        service.enqueueExternal(
                "catalog-product-42-v1",
                "Product",
                "42",
                "catalog.product.changed",
                1,
                "catalog.product.changed",
                payload
        );

        verify(repository).insertIfAbsent(
                eq("catalog-product-42-v1"),
                eq("Product"),
                eq("42"),
                eq("catalog.product.changed"),
                eq("EXTERNAL"),
                eq(1),
                eq("catalog.product.changed"),
                eq(PayloadCanonicalizer.sha256(payload)),
                anyString(),
                any(Instant.class),
                any(Instant.class),
                nullable(String.class)
        );
    }

    @Test
    void reusedExternalEventKeyWithDifferentPayloadIsRejected() {
        Map<String, Object> existingPayload = Map.of(
                "productId", 42L,
                "catalogVersion", 1L,
                "name", "Original"
        );
        when(repository.findByEventKey("catalog-product-42-v1"))
                .thenReturn(Optional.of(existingEvent(existingPayload)));

        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> service.enqueueExternal(
                        "catalog-product-42-v1",
                        "Product",
                        "42",
                        "catalog.product.changed",
                        1,
                        "catalog.product.changed",
                        Map.of(
                                "productId", 42L,
                                "catalogVersion", 1L,
                                "name", "Different"
                        )
                )
        );

        assertTrue(error.getMessage().contains("nội dung khác nhau"));
    }

    private OutboxEvent existingEvent(Map<String, Object> payload) {
        OutboxEvent event = new OutboxEvent();
        event.setEventKey("catalog-product-42-v1");
        event.setAggregateType("Product");
        event.setAggregateId("42");
        event.setEventType("catalog.product.changed");
        event.setDeliveryScope(OutboxDeliveryScope.EXTERNAL);
        event.setEventVersion(1);
        event.setRoutingKey("catalog.product.changed");
        event.setPayloadHash(PayloadCanonicalizer.sha256(payload));
        event.setPayload(new LinkedHashMap<>(payload));
        return event;
    }
}
