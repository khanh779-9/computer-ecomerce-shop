package com.techzone.computer.modules.outbox;

import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.dto.PaymentCaptureResult;
import com.techzone.computer.modules.order.event.OrderEventHandler;
import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.entity.OutboxEventStatus;
import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import com.techzone.computer.modules.outbox.service.OutboxEventProcessor;
import com.techzone.computer.modules.payment.event.PaymentRefundEventHandler;
import com.techzone.computer.modules.payment.service.PaymentRefundService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxEventProcessorTest {

    private static final String CLAIM_TOKEN = "claim-token";

    @Mock
    private OutboxEventRepository outboxEventRepository;
    @Mock
    private OrderEventHandler orderEventHandler;
    @Mock
    private PaymentRefundEventHandler paymentRefundEventHandler;
    @Mock
    private PaymentRefundService paymentRefundService;

    private OutboxEventProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new OutboxEventProcessor(
                outboxEventRepository,
                orderEventHandler,
                paymentRefundEventHandler,
                paymentRefundService
        );
    }

    @Test
    void successfulPaymentAfterExpiryCreatesDurableRefundWorkItem() {
        OutboxEvent event = event("payment.succeeded", Map.of(
                "orderId", 42L,
                "paymentTransactionId", 9L
        ));
        when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));
        when(orderEventHandler.handle("payment.succeeded", event.getPayload()))
                .thenReturn(new PaymentCaptureResult(
                        order("REFUND_REQUIRED"),
                        PaymentCaptureResult.PaymentCaptureDisposition.REFUND_REQUIRED));

        boolean processed = processor.process(1L, CLAIM_TOKEN);

        assertTrue(processed);
        verify(paymentRefundService).requestRefund(
                42L,
                9L,
                "payment-confirmed-after-order-expiry");

        ArgumentCaptor<OutboxEvent> savedCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(savedCaptor.capture());
        assertEquals(OutboxEventStatus.PUBLISHED, savedCaptor.getValue().getStatus());
        assertNotNull(savedCaptor.getValue().getPublishedAt());
    }

    @Test
    void acceptedCaptureDoesNotCreateRefund() {
        OutboxEvent event = event("payment.succeeded", Map.of(
                "orderId", 42L,
                "paymentTransactionId", 9L
        ));
        when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));
        when(orderEventHandler.handle("payment.succeeded", event.getPayload()))
                .thenReturn(new PaymentCaptureResult(
                        order("PAID"),
                        PaymentCaptureResult.PaymentCaptureDisposition.ACCEPTED));

        assertTrue(processor.process(1L, CLAIM_TOKEN));

        verifyNoInteractions(paymentRefundService);
    }

    @Test
    void failedPaymentAttemptDoesNotCancelOrder() {
        OutboxEvent event = event("payment.failed", Map.of(
                "orderId", 42L,
                "paymentTransactionId", 9L
        ));
        when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        assertTrue(processor.process(1L, CLAIM_TOKEN));

        verifyNoInteractions(orderEventHandler, paymentRefundService);
        verify(outboxEventRepository).save(any(OutboxEvent.class));
    }

    @Test
    void refundEventDelegatesToDurableRefundWorkflow() {
        OutboxEvent event = event("payment.refund-required", Map.of(
                "orderId", 42L,
                "paymentTransactionId", 9L
        ));
        when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        boolean processed = processor.process(1L, CLAIM_TOKEN);

        assertTrue(processed);
        verify(paymentRefundEventHandler).handle(event.getPayload());
        verifyNoInteractions(orderEventHandler);
        verify(outboxEventRepository).save(any(OutboxEvent.class));
    }

    @Test
    void failedProjectionMovesEventBackToPendingWithBackoff() {
        OutboxEvent event = event("payment.succeeded", Map.of("orderId", 42L));
        event.setAttempts(0);
        when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        boolean failed = processor.markFailed(
                1L, CLAIM_TOKEN, new IllegalStateException("temporary failure"));

        assertTrue(failed);
        ArgumentCaptor<OutboxEvent> savedCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(savedCaptor.capture());
        OutboxEvent failedEvent = savedCaptor.getValue();
        assertEquals(OutboxEventStatus.PENDING, failedEvent.getStatus());
        assertEquals(1, failedEvent.getAttempts());
        assertEquals("temporary failure", failedEvent.getLastError());
        assertTrue(failedEvent.getAvailableAt().isAfter(Instant.now()));
    }

    @Test
    void paymentCriticalEventIsRetriedAfterMaximumOrdinaryAttempts() {
        OutboxEvent event = event("payment.succeeded", Map.of("orderId", 42L));
        event.setAttempts(9);
        when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        processor.markFailed(
                1L, CLAIM_TOKEN, new IllegalStateException("temporary failure"));

        ArgumentCaptor<OutboxEvent> savedCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(savedCaptor.capture());
        assertEquals(OutboxEventStatus.PENDING, savedCaptor.getValue().getStatus());
        assertEquals(10, savedCaptor.getValue().getAttempts());
    }

    @Test
    void staleClaimTokenCannotOverwriteNewOwner() {
        OutboxEvent event = event("payment.succeeded", Map.of("orderId", 42L));
        event.setLockedBy("new-claim-token");
        when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        boolean processed = processor.process(1L, CLAIM_TOKEN);
        boolean failed = processor.markFailed(
                1L, CLAIM_TOKEN, new IllegalStateException("stale worker"));

        assertFalse(processed);
        assertFalse(failed);
        verifyNoInteractions(orderEventHandler, paymentRefundEventHandler);
        verify(outboxEventRepository, never()).save(any());
    }

    @Test
    void unsupportedEventFailsWithoutBeingMarkedPublished() {
        OutboxEvent event = event("unknown.event", Map.of());
        when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        assertThrows(
                IllegalArgumentException.class,
                () -> processor.process(1L, CLAIM_TOKEN)
        );

        verify(outboxEventRepository, never()).save(any());
    }

    private OutboxEvent event(String type, Map<String, Object> payload) {
        OutboxEvent event = new OutboxEvent();
        event.setId(1L);
        event.setEventKey("event-1");
        event.setEventType(type);
        event.setPayload(payload);
        event.setStatus(OutboxEventStatus.PROCESSING);
        event.setAttempts(0);
        event.setAvailableAt(Instant.now());
        event.setLockedBy(CLAIM_TOKEN);
        return event;
    }

    private OrderResponse order(String status) {
        return new OrderResponse(
                42L, status, "VNPAY", "Nguyen Van A", "0900000000",
                "Address", null, null, 0L, 300000L, 0L, 300000L,
                Instant.now(), List.of()
        );
    }
}
