package com.techzone.computer.modules.payment;

import com.techzone.computer.common.exception.IdempotencyConflictException;
import com.techzone.computer.common.exception.PaymentSessionExpiredException;
import com.techzone.computer.common.security.OrderAccessTokenService;
import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.service.OrderService;
import com.techzone.computer.modules.outbox.service.OutboxService;
import com.techzone.computer.modules.payment.config.VNPayConfig;
import com.techzone.computer.modules.payment.dto.VNPayPaymentRequest;
import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.entity.PaymentTransactionStatus;
import com.techzone.computer.modules.payment.repository.PaymentTransactionEventRepository;
import com.techzone.computer.modules.payment.repository.PaymentTransactionRepository;
import com.techzone.computer.modules.payment.repository.PaymentWebhookEventRepository;
import com.techzone.computer.modules.payment.service.PaymentRefundService;
import com.techzone.computer.modules.payment.service.VNPayServiceImpl;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VNPayPaymentIdempotencyTest {

    private static final String SECRET = "test-secret";
    private static final String KEY = "payment-key-123456";

    @Mock
    private OrderService orderService;
    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;
    @Mock
    private PaymentWebhookEventRepository webhookEventRepository;
    @Mock
    private PaymentTransactionEventRepository transactionEventRepository;
    @Mock
    private OutboxService outboxService;
    @Mock
    private PaymentRefundService paymentRefundService;
    @Mock
    private HttpServletRequest request;

    private VNPayServiceImpl service;

    @BeforeEach
    void setUp() {
        VNPayConfig config = new VNPayConfig();
        config.setHashSecret(SECRET);
        config.setTmnCode("TEST");
        config.setUrl("https://example.test/payment");
        service = new VNPayServiceImpl(
                config,
                orderService,
                new OrderAccessTokenService(SECRET),
                paymentTransactionRepository,
                webhookEventRepository,
                transactionEventRepository,
                outboxService,
                paymentRefundService
        );
        lenient().when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(orderService.getOrderById(42L, 7L, false, null))
                .thenReturn(order());
        when(orderService.getOrderForPayment(42L)).thenReturn(order());
    }

    @Test
    void identicalRetryReturnsTheOriginalPaymentSession() {
        AtomicReference<PaymentTransaction> stored = new AtomicReference<>();
        when(paymentTransactionRepository.findByOrderIdAndIdempotencyKey(42L, KEY))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get()));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(invocation -> {
                    PaymentTransaction transaction = invocation.getArgument(0);
                    if (transaction.getId() == null) {
                        transaction.setId(9L);
                    }
                    stored.set(transaction);
                    return transaction;
                });

        var first = service.createPaymentUrl(
                new VNPayPaymentRequest(42L, "ncb", null), request, 7L, KEY);
        var second = service.createPaymentUrl(
                new VNPayPaymentRequest(42L, " NCB ", null), request, 7L, KEY);

        assertEquals(first.paymentUrl(), second.paymentUrl());
        assertEquals(PaymentTransactionStatus.PENDING, stored.get().getStatus());
        assertNotNull(stored.get().getRequestHash());
        assertEquals(first.paymentUrl(), stored.get().getPaymentUrl());
        verify(paymentTransactionRepository, times(2))
                .acquireIdempotencyLock("payment:42:" + KEY);
    }

    @Test
    void sameKeyWithDifferentPaymentRequestIsRejected() {
        AtomicReference<PaymentTransaction> stored = new AtomicReference<>();
        when(paymentTransactionRepository.findByOrderIdAndIdempotencyKey(42L, KEY))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get()));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(invocation -> {
                    PaymentTransaction transaction = invocation.getArgument(0);
                    if (transaction.getId() == null) {
                        transaction.setId(9L);
                    }
                    stored.set(transaction);
                    return transaction;
                });

        service.createPaymentUrl(
                new VNPayPaymentRequest(42L, "NCB", null), request, 7L, KEY);

        assertThrows(
                IdempotencyConflictException.class,
                () -> service.createPaymentUrl(
                        new VNPayPaymentRequest(42L, "VCB", null), request, 7L, KEY)
        );
    }

    @Test
    void expiredSessionMustBeReplacedWithANewIdempotencyKey() {
        AtomicReference<PaymentTransaction> stored = new AtomicReference<>();
        when(paymentTransactionRepository.findByOrderIdAndIdempotencyKey(42L, KEY))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get()));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(invocation -> {
                    PaymentTransaction transaction = invocation.getArgument(0);
                    if (transaction.getId() == null) {
                        transaction.setId(9L);
                    }
                    stored.set(transaction);
                    return transaction;
                });

        service.createPaymentUrl(
                new VNPayPaymentRequest(42L, "NCB", null), request, 7L, KEY);
        stored.get().setExpiresAt(Instant.now().minusSeconds(1));

        assertThrows(
                PaymentSessionExpiredException.class,
                () -> service.createPaymentUrl(
                        new VNPayPaymentRequest(42L, "NCB", null), request, 7L, KEY)
        );
        assertEquals(PaymentTransactionStatus.EXPIRED, stored.get().getStatus());
    }

    @Test
    void rejectsOrderTotalThatCannotBeRepresentedInProviderMinorUnits() {
        OrderResponse hugeOrder = orderWithTotal(Long.MAX_VALUE);
        when(orderService.getOrderById(42L, 7L, false, null)).thenReturn(hugeOrder);
        when(orderService.getOrderForPayment(42L)).thenReturn(hugeOrder);
        when(paymentTransactionRepository.findByOrderIdAndIdempotencyKey(42L, KEY))
                .thenReturn(Optional.empty());
        when(paymentTransactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(invocation -> {
                    PaymentTransaction transaction = invocation.getArgument(0);
                    transaction.setId(9L);
                    return transaction;
                });

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.createPaymentUrl(
                        new VNPayPaymentRequest(42L, "NCB", null), request, 7L, KEY)
        );

        assertTrue(error.getMessage().contains("giới hạn của cổng thanh toán"));
    }

    @Test
    void exactReplayAfterTerminalSuccessReturnsOriginalUrl() {
        AtomicReference<PaymentTransaction> stored = new AtomicReference<>();
        when(orderService.getOrderForPayment(42L)).thenReturn(order(), paidOrder());
        when(paymentTransactionRepository.findByOrderIdAndIdempotencyKey(42L, KEY))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get()));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(invocation -> {
                    PaymentTransaction transaction = invocation.getArgument(0);
                    if (transaction.getId() == null) {
                        transaction.setId(9L);
                    }
                    stored.set(transaction);
                    return transaction;
                });

        var first = service.createPaymentUrl(
                new VNPayPaymentRequest(42L, "NCB", null), request, 7L, KEY);
        stored.get().setStatus(PaymentTransactionStatus.SUCCEEDED);
        var replay = service.createPaymentUrl(
                new VNPayPaymentRequest(42L, "NCB", null), request, 7L, KEY);

        assertEquals(first.paymentUrl(), replay.paymentUrl());
        assertEquals(PaymentTransactionStatus.SUCCEEDED, stored.get().getStatus());
    }

    private OrderResponse paidOrder() {
        return new OrderResponse(
                42L, "PAID", "VNPay", "Nguyen Van A", "0900000000",
                "Address", null, null, 0L, 300000L, 0L, 300000L,
                Instant.now(), List.of(), Instant.now().plusSeconds(900)
        );
    }

    private OrderResponse orderWithTotal(long total) {
        return new OrderResponse(
                42L, "PENDING", "VNPay", "Nguyen Van A", "0900000000",
                "Address", null, null, 0L, total, 0L, total,
                Instant.now(), List.of(), Instant.now().plusSeconds(900)
        );
    }

    private OrderResponse order() {
        return new OrderResponse(
                42L, "PENDING", "VNPay", "Nguyen Van A", "0900000000",
                "Address", null, null, 0L, 300000L, 0L, 300000L,
                Instant.now(), List.of(), Instant.now().plusSeconds(900)
        );
    }
}
