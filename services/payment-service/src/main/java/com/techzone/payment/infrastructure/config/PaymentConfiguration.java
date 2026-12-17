package com.techzone.payment.infrastructure.config;

import com.techzone.payment.application.PaymentQueryService;
import com.techzone.payment.application.VNPayService;
import com.techzone.payment.domain.port.OrderPaymentPort;
import com.techzone.payment.domain.port.PaymentUrlBuilder;
import com.techzone.payment.domain.port.TransactionRunner;
import com.techzone.payment.domain.repository.PaymentOutboxRepository;
import com.techzone.payment.domain.repository.PaymentRefundRequestRepository;
import com.techzone.payment.domain.repository.PaymentTransactionEventRepository;
import com.techzone.payment.domain.repository.PaymentTransactionRepository;
import com.techzone.payment.domain.repository.PaymentWebhookEventRepository;
import com.techzone.payment.infrastructure.client.HttpOrderPaymentClient;
import com.techzone.payment.infrastructure.vnpay.VNPayUrlBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableConfigurationProperties(VNPayProperties.class)
public class PaymentConfiguration {

    @Bean
    PaymentQueryService paymentQueryService(
            PaymentTransactionRepository transactionRepository,
            PaymentWebhookEventRepository webhookRepository,
            PaymentRefundRequestRepository refundRepository
    ) {
        return new PaymentQueryService(transactionRepository, webhookRepository, refundRepository);
    }

    @Bean
    OrderPaymentPort orderPaymentPort(
            @Value("${techzone.payment.order-service-base-url:http://localhost:8084}") String baseUrl,
            @Value("${techzone.payment.internal-api-key:}") String internalToken,
            ObjectMapper objectMapper
    ) {
        return new HttpOrderPaymentClient(RestClient.builder(), baseUrl, internalToken, objectMapper);
    }

    @Bean
    PaymentUrlBuilder paymentUrlBuilder(VNPayProperties properties) {
        return new VNPayUrlBuilder(properties);
    }

    @Bean
    VNPayService vnPayService(
            OrderPaymentPort orderPort,
            PaymentUrlBuilder urlBuilder,
            PaymentTransactionRepository transactionRepository,
            PaymentWebhookEventRepository webhookRepository,
            PaymentTransactionEventRepository transactionEventRepository,
            PaymentRefundRequestRepository refundRepository,
            PaymentOutboxRepository outboxRepository,
            TransactionRunner transactions,
            VNPayProperties properties,
            @Value("${techzone.orders.payment-timeout-minutes:15}") int paymentTimeoutMinutes
    ) {
        return new VNPayService(
                orderPort, urlBuilder, transactionRepository, webhookRepository,
                transactionEventRepository, refundRepository, outboxRepository, transactions,
                properties.getHashSecret(), paymentTimeoutMinutes);
    }
}
