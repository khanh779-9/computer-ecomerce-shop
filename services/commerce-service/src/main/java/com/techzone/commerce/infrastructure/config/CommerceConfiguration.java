package com.techzone.commerce.infrastructure.config;

import com.techzone.commerce.application.CartService;
import com.techzone.commerce.application.VoucherService;
import com.techzone.commerce.domain.port.TransactionRunner;
import com.techzone.commerce.domain.repository.CartRepository;
import com.techzone.commerce.domain.repository.ProductSnapshotRepository;
import com.techzone.commerce.domain.repository.VoucherRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class CommerceConfiguration {

    @Bean
    Clock commerceClock() {
        return Clock.systemUTC();
    }

    @Bean
    CartService cartService(
            CartRepository cartRepository,
            ProductSnapshotRepository productRepository,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new CartService(cartRepository, productRepository, transactions, clock);
    }

    @Bean
    VoucherService voucherService(
            VoucherRepository voucherRepository,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new VoucherService(voucherRepository, transactions, clock);
    }
}
