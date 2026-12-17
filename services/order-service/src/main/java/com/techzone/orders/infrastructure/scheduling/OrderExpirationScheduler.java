package com.techzone.orders.infrastructure.scheduling;

import com.techzone.orders.application.OrderExpirationProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@ConditionalOnProperty(name = "techzone.orders.expiry-scheduler-enabled", havingValue = "true")
public class OrderExpirationScheduler {

    private final OrderExpirationProcessor processor;

    public OrderExpirationScheduler(OrderExpirationProcessor processor) {
        this.processor = processor;
    }

    @Scheduled(fixedDelayString = "${techzone.orders.expiry-fixed-delay-ms:30000}")
    public void expireDueOrders() {
        processor.expireDueOrders(50, "order-expiry-" + UUID.randomUUID());
    }
}
