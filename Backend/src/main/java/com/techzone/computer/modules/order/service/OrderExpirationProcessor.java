package com.techzone.computer.modules.order.service;

import com.techzone.computer.modules.order.dto.OrderCancellationResult;
import com.techzone.computer.modules.outbox.service.OutboxService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class OrderExpirationProcessor {

    private final OrderService orderService;
    private final OutboxService outboxService;

    public OrderExpirationProcessor(OrderService orderService, OutboxService outboxService) {
        this.orderService = orderService;
        this.outboxService = outboxService;
    }

    @Transactional
    public boolean expire(Long orderId) {
        OrderCancellationResult result = orderService.cancelUnpaidOrderWithResult(
                orderId,
                "payment-timeout"
        );
        if (!result.cancelledNow()) {
            // A concurrent payment, manual cancellation, or another expiry worker
            // already won the row lock. Only the transaction that performed the
            // transition may publish the corresponding expiry event.
            return false;
        }
        outboxService.enqueue(
                "payment-expired-" + orderId,
                "Order",
                orderId.toString(),
                "payment.expired",
                Map.of(
                        "orderId", orderId,
                        "reason", "payment-timeout"
                )
        );
        return true;
    }
}
