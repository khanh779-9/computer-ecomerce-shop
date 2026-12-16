package com.techzone.computer.modules.payment.service;

import com.techzone.computer.modules.order.dto.PaymentCaptureCommand;
import com.techzone.computer.modules.order.dto.PaymentCaptureResult;
import com.techzone.computer.modules.order.service.OrderService;
import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.entity.PaymentTransactionStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Reconciles captured provider transactions that are not yet linked to an
 * accepted order capture and do not have a durable refund work item.
 */
@Service
@RequiredArgsConstructor
public class PaymentReconciliationService {

    private final OrderService orderService;
    private final PaymentRefundService paymentRefundService;

    @Transactional
    public PaymentCaptureResult reconcile(PaymentTransaction transaction) {
        if (transaction == null || transaction.getId() == null) {
            throw new IllegalArgumentException("Thiếu giao dịch thanh toán để đối soát");
        }

        Instant providerPaidAt = transaction.getProviderPaidAt();
        if (providerPaidAt == null) {
            providerPaidAt = transaction.getCompletedAt();
        }
        if (providerPaidAt == null) {
            providerPaidAt = transaction.getUpdatedAt();
        }

        PaymentCaptureResult result = orderService.applyPaymentCapture(
                transaction.getOrderId(),
                new PaymentCaptureCommand(
                        transaction.getId(),
                        providerPaidAt,
                        transaction.getStatus() == PaymentTransactionStatus.REFUND_REQUIRED));

        if (result.disposition() != PaymentCaptureResult.PaymentCaptureDisposition.ACCEPTED) {
            paymentRefundService.requestRefund(
                    transaction.getOrderId(),
                    transaction.getId(),
                    result.disposition()
                            == PaymentCaptureResult.PaymentCaptureDisposition.DUPLICATE_CAPTURE
                            ? "duplicate-payment-capture"
                            : "payment-reconciliation-refund-required");
        }
        return result;
    }
}
