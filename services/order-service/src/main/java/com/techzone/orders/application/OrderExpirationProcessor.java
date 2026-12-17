package com.techzone.orders.application;

import com.techzone.orders.domain.model.CancellationResult;
import com.techzone.orders.domain.port.TransactionRunner;
import com.techzone.orders.domain.repository.OrderRepository;
import com.techzone.orders.domain.repository.OutboxRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

public class OrderExpirationProcessor {

    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final OutboxRepository outboxRepository;
    private final TransactionRunner transactions;
    private final Clock clock;

    public OrderExpirationProcessor(
            OrderRepository orderRepository,
            OrderService orderService,
            OutboxRepository outboxRepository,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.orderRepository = orderRepository;
        this.orderService = orderService;
        this.outboxRepository = outboxRepository;
        this.transactions = transactions;
        this.clock = clock;
    }

    public boolean expire(Long orderId, String correlationId) {
        return Boolean.TRUE.equals(transactions.inTransaction(() -> {
            CancellationResult result = orderService.cancelUnpaidOrder(orderId, "payment-timeout");
            if (!result.cancelledNow()) {
                return false;
            }
            outboxRepository.append(
                    "payment-expired-" + orderId,
                    "Order",
                    orderId.toString(),
                    "payment.expired",
                    "{\"orderId\":" + orderId + ",\"reason\":\"payment-timeout\"}",
                    correlationId
            );
            return true;
        }));
    }

    public int expireDueOrders(int limit, String correlationId) {
        Instant now = clock.instant();
        List<Long> candidates = orderRepository.findExpiredPaymentCandidates(now, limit);
        int expired = 0;
        for (Long orderId : candidates) {
            if (expire(orderId, correlationId)) {
                expired++;
            }
        }
        return expired;
    }
}
