package com.techzone.computer.modules.payment;

import com.techzone.computer.modules.payment.entity.PaymentRefundRequest;
import com.techzone.computer.modules.payment.entity.PaymentRefundStatus;
import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.entity.PaymentTransactionStatus;
import com.techzone.computer.modules.payment.repository.PaymentRefundRequestRepository;
import com.techzone.computer.modules.payment.repository.PaymentTransactionEventRepository;
import com.techzone.computer.modules.payment.repository.PaymentTransactionRepository;
import com.techzone.computer.modules.payment.service.PaymentRefundServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentRefundServiceTest {

    @Mock
    private PaymentRefundRequestRepository refundRequestRepository;
    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;
    @Mock
    private PaymentTransactionEventRepository transactionEventRepository;

    private PaymentRefundServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PaymentRefundServiceImpl(
                refundRequestRepository,
                paymentTransactionRepository,
                transactionEventRepository
        );
    }

    @Test
    void requestRefundCreatesDurablePendingWorkItem() {
        PaymentTransaction transaction = transaction(9L, 42L, PaymentTransactionStatus.SUCCEEDED);
        when(refundRequestRepository.findByPaymentTransactionId(9L)).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(transaction));
        when(refundRequestRepository.save(any(PaymentRefundRequest.class))).thenAnswer(invocation -> {
            PaymentRefundRequest request = invocation.getArgument(0);
            request.setId(20L);
            return request;
        });
        when(paymentTransactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.requestRefund(42L, 9L, "paid-after-expiry");

        assertEquals(20L, response.id());
        assertEquals(42L, response.orderId());
        assertEquals(9L, response.paymentTransactionId());
        assertEquals(300000L, response.amount());
        assertEquals("PENDING", response.status());
        assertEquals("paid-after-expiry", response.reason());
        assertEquals(PaymentTransactionStatus.REFUND_REQUIRED, transaction.getStatus());
        InOrder lockOrder = inOrder(paymentTransactionRepository, refundRequestRepository);
        lockOrder.verify(paymentTransactionRepository).findByIdForUpdate(9L);
        lockOrder.verify(refundRequestRepository).acquireTransactionLock("payment-refund:9");
        verify(transactionEventRepository).save(any());
    }

    @Test
    void requestRefundIsIdempotentPerTransaction() {
        PaymentRefundRequest existing = new PaymentRefundRequest();
        existing.setId(20L);
        existing.setOrderId(42L);
        existing.setPaymentTransactionId(9L);
        existing.setProvider("VNPAY");
        existing.setAmount(300000L);
        existing.setCurrency("VND");
        existing.setReason("paid-after-expiry");
        existing.setStatus(PaymentRefundStatus.PENDING);
        when(refundRequestRepository.findByPaymentTransactionId(9L)).thenReturn(Optional.of(existing));
        when(paymentTransactionRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(
                transaction(9L, 42L, PaymentTransactionStatus.REFUND_REQUIRED)));

        var response = service.requestRefund(42L, 9L, "paid-after-expiry");

        assertEquals(20L, response.id());
        assertEquals("PENDING", response.status());
        verify(paymentTransactionRepository, never()).save(any());
        verifyNoInteractions(transactionEventRepository);
        verify(refundRequestRepository, never()).save(any());
    }

    @Test
    void oneOrderCanHaveSeparateRefundItemsForSeparateCaptures() {
        PaymentTransaction first = transaction(9L, 42L, PaymentTransactionStatus.SUCCEEDED);
        PaymentTransaction second = transaction(10L, 42L, PaymentTransactionStatus.SUCCEEDED);
        when(refundRequestRepository.findByPaymentTransactionId(9L)).thenReturn(Optional.empty());
        when(refundRequestRepository.findByPaymentTransactionId(10L)).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(first));
        when(paymentTransactionRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(second));
        when(refundRequestRepository.save(any(PaymentRefundRequest.class))).thenAnswer(invocation -> {
            PaymentRefundRequest request = invocation.getArgument(0);
            request.setId(request.getPaymentTransactionId());
            return request;
        });

        var firstRefund = service.requestRefund(42L, 9L, "first-capture");
        var secondRefund = service.requestRefund(42L, 10L, "second-capture");

        assertNotEquals(firstRefund.id(), secondRefund.id());
        assertEquals(9L, firstRefund.paymentTransactionId());
        assertEquals(10L, secondRefund.paymentTransactionId());
    }

    @Test
    void requestRefundRejectsTransactionThatWasNeverCaptured() {
        PaymentTransaction transaction = transaction(9L, 42L, PaymentTransactionStatus.FAILED);
        when(refundRequestRepository.findByPaymentTransactionId(9L)).thenReturn(Optional.empty());
        when(paymentTransactionRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(transaction));

        assertThrows(
                IllegalStateException.class,
                () -> service.requestRefund(42L, 9L, "invalid")
        );
        verify(refundRequestRepository, never()).save(any());
    }

    @Test
    void listPendingRefundsReturnsOperationalQueue() {
        PaymentRefundRequest request = new PaymentRefundRequest();
        request.setId(20L);
        request.setOrderId(42L);
        request.setProvider("VNPAY");
        request.setAmount(300000L);
        request.setCurrency("VND");
        request.setReason("paid-after-expiry");
        request.setStatus(PaymentRefundStatus.PENDING);
        when(refundRequestRepository.findByStatusOrderByRequestedAtAsc(PaymentRefundStatus.PENDING))
                .thenReturn(List.of(request));

        var refunds = service.listPendingRefunds();

        assertEquals(1, refunds.size());
        assertEquals(42L, refunds.get(0).orderId());
        assertEquals("PENDING", refunds.get(0).status());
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
        transaction.setProviderReference("TZ42-reference-" + id);
        transaction.setAmount(300000L);
        transaction.setCurrency("VND");
        transaction.setStatus(status);
        return transaction;
    }
}
