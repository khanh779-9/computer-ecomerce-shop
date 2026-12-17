package com.techzone.orders.infrastructure.config;

import com.techzone.orders.application.OrderExpirationProcessor;
import com.techzone.orders.application.OrderService;
import com.techzone.orders.domain.port.OrderAccessTokenIssuer;
import com.techzone.orders.domain.port.TransactionRunner;
import com.techzone.orders.domain.port.VoucherReservationPort;
import com.techzone.orders.domain.repository.InventoryRepository;
import com.techzone.orders.domain.repository.OrderRepository;
import com.techzone.orders.domain.repository.OutboxRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class OrderConfiguration {

    @Bean
    Clock orderClock() {
        return Clock.systemUTC();
    }

    @Bean
    OrderService orderService(
            OrderRepository orderRepository,
            InventoryRepository inventoryRepository,
            VoucherReservationPort voucherPort,
            TransactionRunner transactions,
            Clock clock,
            @Value("${techzone.orders.payment-timeout-minutes:15}") int paymentTimeoutMinutes
    ) {
        return new OrderService(orderRepository, inventoryRepository, voucherPort, transactions,
                clock, paymentTimeoutMinutes);
    }

    @Bean
    OrderExpirationProcessor orderExpirationProcessor(
            OrderRepository orderRepository,
            OrderService orderService,
            OutboxRepository outboxRepository,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new OrderExpirationProcessor(orderRepository, orderService, outboxRepository,
                transactions, clock);
    }
}
