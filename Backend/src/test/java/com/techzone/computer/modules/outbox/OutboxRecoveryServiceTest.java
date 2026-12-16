package com.techzone.computer.modules.outbox;

import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.entity.OutboxEventRecoveryAudit;
import com.techzone.computer.modules.outbox.entity.OutboxEventStatus;
import com.techzone.computer.modules.outbox.repository.OutboxEventRecoveryAuditRepository;
import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import com.techzone.computer.modules.outbox.service.OutboxRecoveryService;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxRecoveryServiceTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;
    @Mock
    private OutboxEventRecoveryAuditRepository recoveryAuditRepository;

    private OutboxRecoveryService service;

    @BeforeEach
    void setUp() {
        service = new OutboxRecoveryService(
                outboxEventRepository,
                recoveryAuditRepository
        );
    }

    @Test
    void requeueFailedEventResetsAttemptStateAndWritesAudit() {
        OutboxEvent event = event(OutboxEventStatus.FAILED);
        event.setAttempts(10);
        event.setLastError("permanent failure");
        event.setLockedAt(Instant.now());
        event.setLockedBy("old-worker");
        when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));
        when(outboxEventRepository.save(event)).thenReturn(event);

        var response = service.requeueFailed(1L, "operator@example.com", "provider fixed");

        assertEquals(1L, response.eventId());
        assertEquals("PENDING", response.status());
        assertEquals(0, response.attempts());
        assertEquals(OutboxEventStatus.PENDING, event.getStatus());
        assertNull(event.getLastError());
        assertNull(event.getLockedAt());
        assertNull(event.getLockedBy());
        assertNotNull(event.getAvailableAt());

        ArgumentCaptor<OutboxEventRecoveryAudit> auditCaptor =
                ArgumentCaptor.forClass(OutboxEventRecoveryAudit.class);
        verify(recoveryAuditRepository).save(auditCaptor.capture());
        OutboxEventRecoveryAudit audit = auditCaptor.getValue();
        assertEquals(1L, audit.getEventId());
        assertEquals("REQUEUE_FAILED", audit.getAction());
        assertEquals("operator@example.com", audit.getActor());
        assertEquals("provider fixed", audit.getReason());
        assertNotNull(audit.getCreatedAt());
    }

    @Test
    void requeueRejectsEventThatIsNotFailed() {
        OutboxEvent event = event(OutboxEventStatus.PENDING);
        when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        assertThrows(
                IllegalStateException.class,
                () -> service.requeueFailed(1L, "operator", "not failed")
        );

        verify(outboxEventRepository, never()).save(any());
        verifyNoInteractions(recoveryAuditRepository);
    }

    @Test
    void requeueRequiresActorAndReason() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.requeueFailed(1L, " ", "reason")
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> service.requeueFailed(1L, "operator", " ")
        );

        verifyNoInteractions(recoveryAuditRepository);
    }

    private OutboxEvent event(OutboxEventStatus status) {
        OutboxEvent event = new OutboxEvent();
        event.setId(1L);
        event.setEventKey("event-1");
        event.setAggregateType("Order");
        event.setAggregateId("42");
        event.setEventType("test.event");
        event.setPayload(Map.of("orderId", 42L));
        event.setStatus(status);
        event.setAttempts(0);
        event.setAvailableAt(Instant.now());
        return event;
    }

}
