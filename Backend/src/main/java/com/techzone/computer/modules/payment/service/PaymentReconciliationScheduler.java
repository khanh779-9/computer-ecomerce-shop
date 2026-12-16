package com.techzone.computer.modules.payment.service;

import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.repository.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentReconciliationScheduler {

    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentReconciliationService reconciliationService;

    @Value("${techzone.payments.reconciliation-batch-size:100}")
    private int batchSize = 100;

    @Scheduled(
            fixedDelayString = "${techzone.payments.reconciliation-fixed-delay-ms:60000}",
            initialDelayString = "${techzone.payments.reconciliation-initial-delay-ms:15000}")
    public void reconcileCapturedTransactions() {
        List<PaymentTransaction> candidates = paymentTransactionRepository
                .findReconciliationCandidates(batchSize);
        for (PaymentTransaction transaction : candidates) {
            try {
                reconciliationService.reconcile(transaction);
            } catch (Exception e) {
                // One inconsistent transaction must not stop the reconciliation
                // batch. The next cycle retries it and the error remains visible.
                log.error(
                        "Payment reconciliation failed for transaction {} on order {}",
                        transaction.getId(),
                        transaction.getOrderId(),
                        e);
            }
        }
    }
}
