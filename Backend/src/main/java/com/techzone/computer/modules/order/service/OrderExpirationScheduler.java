package com.techzone.computer.modules.order.service;

import com.techzone.computer.modules.order.entity.OrderStatus;
import com.techzone.computer.modules.order.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderExpirationScheduler {

    private final OrderRepository orderRepository;
    private final OrderExpirationProcessor expirationProcessor;

    @Value("${techzone.orders.payment-callback-grace-seconds:120}")
    private long paymentCallbackGraceSeconds = 120L;

    @Scheduled(fixedDelay = 60_000L, initialDelay = 30_000L)
    public void expireUnpaidOrders() {
        List<OrderStatus> statuses = List.of(OrderStatus.PENDING, OrderStatus.CONFIRMED);
        // Give delayed provider callbacks a bounded grace period. A capture
        // committed during this window can still settle the order atomically.
        Instant cancellationCutoff = Instant.now().minusSeconds(paymentCallbackGraceSeconds);
        orderRepository
                .findByStatusInAndPaymentDeadlineAtLessThanEqualAndDeletedAtIsNull(
                        statuses,
                        cancellationCutoff,
                        PageRequest.of(0, 100)
                )
                .forEach(order -> {
                    try {
                        if (expirationProcessor.expire(order.getId())) {
                            log.info("Expired unpaid order #{} and released its reservations", order.getId());
                        } else {
                            log.info("Skipped expiry for order #{} because its state changed concurrently", order.getId());
                        }
                    } catch (Exception e) {
                        // One bad order must not block the rest of the expiry
                        // batch; the next scheduler run can retry it.
                        log.error("Unable to expire unpaid order #{}", order.getId(), e);
                    }
                });
    }
}
