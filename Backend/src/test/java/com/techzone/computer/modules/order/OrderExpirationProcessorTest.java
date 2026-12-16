package com.techzone.computer.modules.order;

import com.techzone.computer.modules.order.dto.OrderCancellationResult;
import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.service.OrderExpirationProcessor;
import com.techzone.computer.modules.order.service.OrderService;
import com.techzone.computer.modules.outbox.service.OutboxService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderExpirationProcessorTest {

    @Mock
    private OrderService orderService;
    @Mock
    private OutboxService outboxService;

    @Test
    void cancellationAndExpiryEventAreAppliedTogether() {
        OrderExpirationProcessor processor = new OrderExpirationProcessor(
                orderService,
                outboxService
        );
        when(orderService.cancelUnpaidOrderWithResult(42L, "payment-timeout"))
                .thenReturn(new OrderCancellationResult(order(42L, "CANCELLED"), true));

        assertTrue(processor.expire(42L));

        verify(outboxService).enqueue(
                eq("payment-expired-42"),
                eq("Order"),
                eq("42"),
                eq("payment.expired"),
                any()
        );
    }

    @Test
    void concurrentPaidStateDoesNotPublishFalseExpiryEvent() {
        OrderExpirationProcessor processor = new OrderExpirationProcessor(
                orderService,
                outboxService
        );
        when(orderService.cancelUnpaidOrderWithResult(42L, "payment-timeout"))
                .thenReturn(new OrderCancellationResult(order(42L, "PAID"), false));

        assertFalse(processor.expire(42L));

        verify(outboxService, never()).enqueue(
                any(),
                any(),
                any(),
                any(),
                any()
        );
    }

    @Test
    void alreadyCancelledOrderDoesNotPublishAnotherExpiryEvent() {
        OrderExpirationProcessor processor = new OrderExpirationProcessor(
                orderService,
                outboxService
        );
        when(orderService.cancelUnpaidOrderWithResult(42L, "payment-timeout"))
                .thenReturn(new OrderCancellationResult(order(42L, "CANCELLED"), false));

        assertFalse(processor.expire(42L));

        verify(outboxService, never()).enqueue(
                any(),
                any(),
                any(),
                any(),
                any()
        );
    }

    private OrderResponse order(Long id, String status) {
        return new OrderResponse(
                id,
                status,
                "VNPAY",
                "Customer",
                "0123456789",
                "Address",
                null,
                null,
                0L,
                100_000L,
                0L,
                100_000L,
                Instant.now(),
                List.of()
        );
    }
}
