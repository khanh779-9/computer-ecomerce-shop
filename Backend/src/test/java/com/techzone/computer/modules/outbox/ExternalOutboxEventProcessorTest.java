package com.techzone.computer.modules.outbox;

import com.techzone.computer.modules.outbox.entity.OutboxDeliveryScope;
import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.entity.OutboxEventStatus;
import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import com.techzone.computer.modules.outbox.service.ExternalEventPublisher;
import com.techzone.computer.modules.outbox.service.ExternalOutboxEventProcessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExternalOutboxEventProcessorTest {

    private static final String CLAIM_TOKEN = "external-claim";

    @Mock
    private OutboxEventRepository repository;
    @Mock
    private ExternalEventPublisher publisher;

    private ExternalOutboxEventProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new ExternalOutboxEventProcessor(repository, publisher);
    }

    @Test
    void brokerConfirmIsRequiredBeforeEventIsMarkedPublished() {
        OutboxEvent event = event();
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        assertTrue(processor.process(1L, CLAIM_TOKEN));

        verify(publisher).publish(event);
        ArgumentCaptor<OutboxEvent> saved = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository).save(saved.capture());
        assertEquals(OutboxEventStatus.PUBLISHED, saved.getValue().getStatus());
        assertNotNull(saved.getValue().getPublishedAt());
    }

    @Test
    void publishFailureReturnsEventToPendingWithBackoff() {
        OutboxEvent event = event();
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        assertTrue(processor.markFailed(1L, CLAIM_TOKEN,
                new IllegalStateException("broker unavailable")));

        ArgumentCaptor<OutboxEvent> saved = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository).save(saved.capture());
        assertEquals(OutboxEventStatus.PENDING, saved.getValue().getStatus());
        assertEquals(1, saved.getValue().getAttempts());
        assertTrue(saved.getValue().getAvailableAt().isAfter(Instant.now()));
    }

    @Test
    void staleClaimCannotPublishOrOverwriteEvent() {
        OutboxEvent event = event();
        event.setLockedBy("new-owner");
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        assertFalse(processor.process(1L, CLAIM_TOKEN));
        assertFalse(processor.markFailed(1L, CLAIM_TOKEN,
                new IllegalStateException("stale")));
    }

    private OutboxEvent event() {
        OutboxEvent event = new OutboxEvent();
        event.setId(1L);
        event.setEventKey("catalog-product-42-v1");
        event.setEventType("catalog.product.changed");
        event.setDeliveryScope(OutboxDeliveryScope.EXTERNAL);
        event.setEventVersion(1);
        event.setRoutingKey("catalog.product.changed");
        event.setPayload(Map.of("productId", 42L));
        event.setStatus(OutboxEventStatus.PROCESSING);
        event.setAttempts(0);
        event.setAvailableAt(Instant.now());
        event.setLockedBy(CLAIM_TOKEN);
        return event;
    }
}
