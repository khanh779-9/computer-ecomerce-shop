package com.techzone.computer.modules.payment;

import com.techzone.computer.common.exception.PaymentEventProcessingException;
import com.techzone.computer.common.security.OrderAccessTokenService;
import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.dto.PaymentCaptureCommand;
import com.techzone.computer.modules.order.dto.PaymentCaptureResult;
import com.techzone.computer.modules.order.service.OrderService;
import com.techzone.computer.modules.outbox.service.OutboxService;
import com.techzone.computer.modules.payment.config.VNPayConfig;
import com.techzone.computer.modules.payment.dto.VNPayCallbackResponse;
import com.techzone.computer.modules.payment.dto.VNPayIpnResponse;
import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.entity.PaymentTransactionStatus;
import com.techzone.computer.modules.payment.entity.PaymentWebhookEvent;
import com.techzone.computer.modules.payment.entity.PaymentWebhookStatus;
import com.techzone.computer.modules.payment.repository.PaymentTransactionEventRepository;
import com.techzone.computer.modules.payment.repository.PaymentTransactionRepository;
import com.techzone.computer.modules.payment.repository.PaymentWebhookEventRepository;
import com.techzone.computer.modules.payment.service.PaymentRefundService;
import com.techzone.computer.modules.payment.service.VNPayServiceImpl;
import com.techzone.computer.modules.payment.util.VNPayUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VNPayServiceTest {

    private static final String SECRET = "test-secret";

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
    }

    @Test
    void callbackRejectsMissingSignature() {
        VNPayCallbackResponse response = service.processCallback(Map.of("vnp_TxnRef", "100_123"));

        assertEquals("INVALID_HASH", response.status());
        verifyNoInteractions(orderService, paymentTransactionRepository, webhookEventRepository);
    }

    @Test
    void callbackRejectsInvalidSignature() {
        Map<String, String> params = signedParams("100_123", "00", "33000000");
        params.put("vnp_SecureHash", "invalid");

        VNPayCallbackResponse response = service.processCallback(params);

        assertEquals("INVALID_HASH", response.status());
        verifyNoInteractions(orderService, paymentTransactionRepository, webhookEventRepository);
    }

    @Test
    void callbackRecordsLedgerAndAppliesCaptureToOrder() {
        Map<String, String> params = signedParams("100_123", "00", "33000000");
        PaymentTransaction transaction = transaction(100L, "100_123", 330000L, PaymentTransactionStatus.PENDING);
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByProviderAndProviderReference("VNPAY", "100_123"))
                .thenReturn(Optional.of(transaction));
        when(orderService.applyPaymentCapture(eq(100L), any(PaymentCaptureCommand.class)))
                .thenReturn(acceptedCapture());
        when(paymentTransactionRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(transaction));

        VNPayCallbackResponse response = service.processCallback(params);

        assertEquals("SUCCESS", response.status());
        assertEquals(100L, response.orderId());
        assertEquals(PaymentTransactionStatus.SUCCEEDED, transaction.getStatus());
        verify(webhookEventRepository).acquireEventLock(any());
        verify(paymentTransactionRepository).acquireProviderReferenceLock("VNPAY:100_123");
        verify(orderService).applyPaymentCapture(eq(100L), any(PaymentCaptureCommand.class));
        verify(outboxService).enqueue(
                eq("payment-succeeded-1"),
                eq("Order"),
                eq("100"),
                eq("payment.succeeded"),
                any());
        verifyNoInteractions(paymentRefundService);
    }

    @Test
    void callbackRejectsAmountMismatch() {
        Map<String, String> params = signedParams("100_123", "00", "33000000");
        PaymentTransaction transaction = transaction(100L, "100_123", 300000L, PaymentTransactionStatus.PENDING);
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByProviderAndProviderReference("VNPAY", "100_123"))
                .thenReturn(Optional.of(transaction));

        VNPayCallbackResponse response = service.processCallback(params);

        assertEquals("AMOUNT_MISMATCH", response.status());
        verify(outboxService, never()).enqueue(any(), any(), any(), any(), any());
    }

    @Test
    void callbackRejectsAmountThatIsNotAnIntegralVndValue() {
        Map<String, String> params = signedParams("100_123", "00", "33000099");
        PaymentTransaction transaction = transaction(100L, "100_123", 330000L, PaymentTransactionStatus.PENDING);
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByProviderAndProviderReference("VNPAY", "100_123"))
                .thenReturn(Optional.of(transaction));

        VNPayCallbackResponse response = service.processCallback(params);

        assertEquals("AMOUNT_MISMATCH", response.status());
        verify(outboxService, never()).enqueue(any(), any(), any(), any(), any());
    }

    @Test
    void callbackReportsMissingOrder() {
        Map<String, String> params = signedParams("100_123", "00", "33000000");
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByProviderAndProviderReference("VNPAY", "100_123"))
                .thenReturn(Optional.empty());
        when(orderService.getOrderById(100L)).thenThrow(new NoSuchElementException());

        VNPayCallbackResponse response = service.processCallback(params);

        assertEquals("ORDER_NOT_FOUND", response.status());
    }

    @Test
    void ipnIsIdempotentForAlreadyProcessedEvent() {
        Map<String, String> params = signedParams("100_123", "00", "33000000");
        PaymentWebhookEvent event = processedEvent(params);
        PaymentTransaction transaction = transaction(
                100L, "100_123", 330000L, PaymentTransactionStatus.SUCCEEDED);
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.of(event));
        when(paymentTransactionRepository.findByProviderAndProviderReference("VNPAY", "100_123"))
                .thenReturn(Optional.of(transaction));

        VNPayIpnResponse response = service.processIpn(params);

        assertEquals("02", response.RspCode());
        verify(outboxService, never()).enqueue(any(), any(), any(), any(), any());
    }

    @Test
    void duplicateRejectedAmountMismatchReturnsSameResult() {
        Map<String, String> params = signedParams("100_123", "00", "33000000");
        PaymentWebhookEvent event = processedEvent(params);
        event.setStatus(PaymentWebhookStatus.REJECTED);
        event.setProcessingResult("AMOUNT_MISMATCH");
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.of(event));

        VNPayCallbackResponse response = service.processCallback(params);

        assertEquals("AMOUNT_MISMATCH", response.status());
        verifyNoInteractions(outboxService);
    }

    @Test
    void duplicateEventWithDifferentPayloadIsRejected() {
        Map<String, String> params = signedParams("100_123", "00", "33000000");
        PaymentWebhookEvent event = processedEvent(params);
        event.setPayloadHash("0".repeat(64));
        event.setPayload("vnp_Amount=1&vnp_TxnRef=100_123");
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.of(event));

        VNPayCallbackResponse response = service.processCallback(params);

        assertEquals("PAYLOAD_CONFLICT", response.status());
        verifyNoInteractions(paymentTransactionRepository, outboxService);
    }

    @Test
    void lateFailureCallbackCannotDowngradeCapturedPayment() {
        Map<String, String> params = signedParams("100_123", "99", "33000000");
        PaymentTransaction transaction = transaction(
                100L, "100_123", 330000L, PaymentTransactionStatus.SUCCEEDED);
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByProviderAndProviderReference("VNPAY", "100_123"))
                .thenReturn(Optional.of(transaction));
        when(paymentTransactionRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(transaction));

        VNPayCallbackResponse response = service.processCallback(params);

        assertEquals("SUCCESS", response.status());
        assertEquals(PaymentTransactionStatus.SUCCEEDED, transaction.getStatus());
        verifyNoInteractions(outboxService);
    }

    @Test
    void failedAttemptDoesNotCancelTheOrderAggregate() {
        Map<String, String> params = signedParams("100_123", "99", "33000000");
        PaymentTransaction transaction = transaction(
                100L, "100_123", 330000L, PaymentTransactionStatus.PENDING);
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByProviderAndProviderReference("VNPAY", "100_123"))
                .thenReturn(Optional.of(transaction));
        when(paymentTransactionRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(transaction));

        VNPayCallbackResponse response = service.processCallback(params);

        assertEquals("FAILED", response.status());
        verify(orderService, never()).cancelUnpaidOrder(anyLong(), anyString());
        verify(orderService, never()).applyPaymentCapture(anyLong(), any());
    }

    @Test
    void captureAfterExpiryCreatesDurableRefundWorkItem() {
        Map<String, String> params = signedParams("100_123", "00", "33000000");
        PaymentTransaction transaction = transaction(100L, "100_123", 330000L, PaymentTransactionStatus.PENDING);
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByProviderAndProviderReference("VNPAY", "100_123"))
                .thenReturn(Optional.of(transaction));
        when(orderService.applyPaymentCapture(eq(100L), any(PaymentCaptureCommand.class)))
                .thenReturn(new PaymentCaptureResult(
                        order(100L, "REFUND_REQUIRED", 330000L),
                        PaymentCaptureResult.PaymentCaptureDisposition.REFUND_REQUIRED));
        when(paymentTransactionRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(transaction));

        VNPayCallbackResponse response = service.processCallback(params);

        assertEquals("SUCCESS", response.status());
        assertEquals(PaymentTransactionStatus.REFUND_REQUIRED, transaction.getStatus());
        verify(paymentRefundService).requestRefund(100L, 1L, "payment-confirmed-after-order-expiry");
    }

    @Test
    void unexpectedProcessingFailurePropagatesForProviderRetry() {
        Map<String, String> params = signedParams("100_123", "00", "33000000");
        PaymentTransaction transaction = transaction(
                100L, "100_123", 330000L, PaymentTransactionStatus.PENDING);
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByProviderAndProviderReference("VNPAY", "100_123"))
                .thenReturn(Optional.of(transaction));
        when(orderService.applyPaymentCapture(eq(100L), any(PaymentCaptureCommand.class)))
                .thenReturn(acceptedCapture());
        when(paymentTransactionRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(transaction));
        when(outboxService.enqueue(any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("outbox unavailable"));

        assertThrows(
                PaymentEventProcessingException.class,
                () -> service.processCallback(params)
        );
    }

    private Map<String, String> signedParams(String txnRef, String responseCode, String amount) {
        Map<String, String> params = new HashMap<>();
        params.put("vnp_TxnRef", txnRef);
        params.put("vnp_ResponseCode", responseCode);
        params.put("vnp_Amount", amount);
        params.put("vnp_TransactionNo", "987654");
        params.put("vnp_SecureHash", VNPayUtil.hashAllFields(params, SECRET));
        return params;
    }

    private PaymentWebhookEvent processedEvent(Map<String, String> params) {
        String payload = semanticPayload(params);
        PaymentWebhookEvent event = new PaymentWebhookEvent();
        event.setEventKey("VNPAY:987654:00");
        event.setProviderReference("100_123");
        event.setStatus(PaymentWebhookStatus.PROCESSED);
        event.setProcessingResult("SUCCESS");
        event.setPayload(payload);
        event.setPayloadHash(sha256(payload));
        return event;
    }

    private String semanticPayload(Map<String, String> params) {
        Map<String, String> sorted = new TreeMap<>(params);
        sorted.remove("vnp_SecureHash");
        sorted.remove("vnp_SecureHashType");
        return sorted.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .reduce((left, right) -> left + "&" + right)
                .orElse("");
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private PaymentTransaction transaction(
            Long orderId,
            String providerReference,
            Long amount,
            PaymentTransactionStatus status
    ) {
        PaymentTransaction transaction = new PaymentTransaction();
        transaction.setId(1L);
        transaction.setOrderId(orderId);
        transaction.setProvider("VNPAY");
        transaction.setProviderReference(providerReference);
        transaction.setAmount(amount);
        transaction.setCurrency("VND");
        transaction.setStatus(status);
        transaction.setCreatedAt(Instant.now());
        transaction.setUpdatedAt(Instant.now());
        return transaction;
    }

    private PaymentCaptureResult acceptedCapture() {
        return new PaymentCaptureResult(
                order(100L, "PAID", 330000L),
                PaymentCaptureResult.PaymentCaptureDisposition.ACCEPTED);
    }

    private OrderResponse order(Long id, String status, Long total) {
        return new OrderResponse(
                id, status, "VNPay", "Nguyen Van A", "0900000000",
                "Address", null, null, 0L, total, 0L, total,
                Instant.now(), java.util.List.of()
        );
    }
}
