package com.techzone.payment.application;

import com.techzone.payment.domain.model.PageResult;
import com.techzone.payment.domain.model.PaymentRefundRequest;
import com.techzone.payment.domain.model.PaymentTransaction;
import com.techzone.payment.domain.repository.PaymentRefundRequestRepository;
import com.techzone.payment.domain.repository.PaymentTransactionRepository;
import com.techzone.payment.domain.repository.PaymentWebhookEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentQueryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

    @Mock
    private PaymentTransactionRepository transactions;
    @Mock
    private PaymentWebhookEventRepository webhooks;
    @Mock
    private PaymentRefundRequestRepository refunds;

    private PaymentQueryService service;

    @BeforeEach
    void setUp() {
        service = new PaymentQueryService(transactions, webhooks, refunds);
    }

    @Test
    void listTransactionsNormalizesStatusFilter() {
        when(transactions.findPage("SUCCEEDED", 0, 20))
                .thenReturn(new PageResult<>(List.of(), 0, 20, 0, 0));

        service.getTransactions(" succeeded ", 0, 20);

        verify(transactions).findPage("SUCCEEDED", 0, 20);
    }

    @Test
    void blankStatusMeansNoFilter() {
        when(transactions.findPage(null, 1, 10))
                .thenReturn(new PageResult<>(List.of(), 1, 10, 0, 0));

        service.getTransactions("  ", 1, 10);

        verify(transactions).findPage(null, 1, 10);
    }

    @Test
    void missingTransactionIsNotFound() {
        when(transactions.findById(404L)).thenReturn(Optional.empty());

        NoSuchElementException error = assertThrows(NoSuchElementException.class,
                () -> service.getTransaction(404L));
        assertEquals("Không tìm thấy giao dịch thanh toán ID: 404", error.getMessage());
    }

    @Test
    void pendingRefundsAreReturned() {
        PaymentRefundRequest request = new PaymentRefundRequest(
                1L, 42L, 9L, "VNPAY", "REF-1", 100_000L, "VND", "Khách hủy",
                "PENDING", null, NOW, NOW, null);
        when(refunds.findPending()).thenReturn(List.of(request));

        List<PaymentRefundRequest> result = service.getPendingRefunds();

        assertEquals(1, result.size());
        assertEquals(42L, result.get(0).orderId());
    }

    @Test
    void transactionLookupReturnsLedgerRow() {
        PaymentTransaction tx = new PaymentTransaction(
                9L, 42L, "VNPAY", "key-1", "hash", "https://pay", "REF-1", "TXN-1",
                100_000L, "VND", "SUCCEEDED", "NCB", NOW, NOW, NOW, NOW, NOW);
        when(transactions.findById(9L)).thenReturn(Optional.of(tx));

        assertEquals("SUCCEEDED", service.getTransaction(9L).status());
    }
}
