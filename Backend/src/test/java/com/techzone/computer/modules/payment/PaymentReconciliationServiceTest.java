package com.techzone.computer.modules.payment;

import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.dto.PaymentCaptureCommand;
import com.techzone.computer.modules.order.dto.PaymentCaptureResult;
import com.techzone.computer.modules.order.service.OrderService;
import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.entity.PaymentTransactionStatus;
import com.techzone.computer.modules.payment.service.PaymentReconciliationService;
import com.techzone.computer.modules.payment.service.PaymentRefundService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentReconciliationServiceTest {

    @Mock
    private OrderService orderService;
    @Mock
    private PaymentRefundService paymentRefundService;

    private PaymentReconciliationService service;

    @BeforeEach
    void setUp() {
        service = new PaymentReconciliationService(orderService, paymentRefundService);
    }

    @Test
    void acceptedCaptureIsLinkedWithoutCreatingRefund() {
        PaymentTransaction transaction = transaction(9L, 42L, PaymentTransactionStatus.SUCCEEDED);
        PaymentCaptureResult expected = new PaymentCaptureResult(
                order("PAID"),
                PaymentCaptureResult.PaymentCaptureDisposition.ACCEPTED);
        when(orderService.applyPaymentCapture(eq(42L), any(PaymentCaptureCommand.class)))
                .thenReturn(expected);

        PaymentCaptureResult actual = service.reconcile(transaction);

        assertSame(expected, actual);
        ArgumentCaptor<PaymentCaptureCommand> commandCaptor =
                ArgumentCaptor.forClass(PaymentCaptureCommand.class);
        verify(orderService).applyPaymentCapture(eq(42L), commandCaptor.capture());
        assertEquals(9L, commandCaptor.getValue().paymentTransactionId());
        assertEquals(transaction.getProviderPaidAt(), commandCaptor.getValue().providerPaidAt());
        verifyNoInteractions(paymentRefundService);
    }

    @Test
    void duplicateCaptureCreatesRefundForThatTransaction() {
        PaymentTransaction transaction = transaction(9L, 42L, PaymentTransactionStatus.SUCCEEDED);
        when(orderService.applyPaymentCapture(eq(42L), any(PaymentCaptureCommand.class)))
                .thenReturn(new PaymentCaptureResult(
                        order("PAID"),
                        PaymentCaptureResult.PaymentCaptureDisposition.DUPLICATE_CAPTURE));

        service.reconcile(transaction);

        verify(paymentRefundService).requestRefund(
                42L,
                9L,
                "duplicate-payment-capture");
    }

    @Test
    void refundRequiredCaptureCreatesDurableRefundWorkItem() {
        PaymentTransaction transaction = transaction(
                9L, 42L, PaymentTransactionStatus.REFUND_REQUIRED);
        when(orderService.applyPaymentCapture(eq(42L), any(PaymentCaptureCommand.class)))
                .thenReturn(new PaymentCaptureResult(
                        order("REFUND_REQUIRED"),
                        PaymentCaptureResult.PaymentCaptureDisposition.REFUND_REQUIRED));

        service.reconcile(transaction);

        verify(paymentRefundService).requestRefund(
                42L,
                9L,
                "payment-reconciliation-refund-required");
    }

    private PaymentTransaction transaction(
            Long id,
            Long orderId,
            PaymentTransactionStatus status
    ) {
        PaymentTransaction transaction = new PaymentTransaction();
        transaction.setId(id);
        transaction.setOrderId(orderId);
        transaction.setProvider("VNPAY");
        transaction.setProviderReference("TZ-" + id);
        transaction.setAmount(300000L);
        transaction.setCurrency("VND");
        transaction.setStatus(status);
        transaction.setProviderPaidAt(Instant.parse("2026-12-16T10:00:00Z"));
        return transaction;
    }

    private OrderResponse order(String status) {
        return new OrderResponse(
                42L, status, "VNPAY", "Nguyen Van A", "0900000000",
                "Address", null, null, 0L, 300000L, 0L, 300000L,
                Instant.now(), List.of()
        );
    }
}
