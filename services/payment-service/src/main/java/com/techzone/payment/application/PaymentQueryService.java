package com.techzone.payment.application;

import com.techzone.payment.domain.model.PageResult;
import com.techzone.payment.domain.model.PaymentRefundRequest;
import com.techzone.payment.domain.model.PaymentTransaction;
import com.techzone.payment.domain.model.PaymentWebhookEvent;
import com.techzone.payment.domain.repository.PaymentRefundRequestRepository;
import com.techzone.payment.domain.repository.PaymentTransactionRepository;
import com.techzone.payment.domain.repository.PaymentWebhookEventRepository;

import java.util.List;
import java.util.NoSuchElementException;

/** Read-only operations surface for the payment ledger and refund queue. */
public class PaymentQueryService {

    private final PaymentTransactionRepository transactionRepository;
    private final PaymentWebhookEventRepository webhookRepository;
    private final PaymentRefundRequestRepository refundRepository;

    public PaymentQueryService(
            PaymentTransactionRepository transactionRepository,
            PaymentWebhookEventRepository webhookRepository,
            PaymentRefundRequestRepository refundRepository
    ) {
        this.transactionRepository = transactionRepository;
        this.webhookRepository = webhookRepository;
        this.refundRepository = refundRepository;
    }

    public PageResult<PaymentTransaction> getTransactions(String status, int page, int size) {
        return transactionRepository.findPage(normalizeStatus(status), page, size);
    }

    public PaymentTransaction getTransaction(Long id) {
        return transactionRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException(
                        "Không tìm thấy giao dịch thanh toán ID: " + id));
    }

    public List<PaymentTransaction> getTransactionsByOrder(Long orderId) {
        return transactionRepository.findByOrderId(orderId);
    }

    public PageResult<PaymentWebhookEvent> getWebhooks(String status, int page, int size) {
        return webhookRepository.findPage(normalizeStatus(status), page, size);
    }

    public PaymentWebhookEvent getWebhook(Long id) {
        return webhookRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException(
                        "Không tìm thấy webhook thanh toán ID: " + id));
    }

    public List<PaymentRefundRequest> getPendingRefunds() {
        return refundRepository.findPending();
    }

    public PageResult<PaymentRefundRequest> getRefunds(String status, int page, int size) {
        return refundRepository.findPage(normalizeStatus(status), page, size);
    }

    public PaymentRefundRequest getRefund(Long id) {
        return refundRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException(
                        "Không tìm thấy yêu cầu hoàn tiền ID: " + id));
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        return status.trim().toUpperCase();
    }
}
