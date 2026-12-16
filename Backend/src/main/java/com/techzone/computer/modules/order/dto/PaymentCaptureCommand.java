package com.techzone.computer.modules.order.dto;

import java.time.Instant;

/**
 * A verified provider capture that must be applied to an order while the
 * order row is locked.
 *
 * @param paymentTransactionId internal payment ledger transaction id
 * @param providerPaidAt provider-reported capture time
 * @param refundRequired whether this transaction is already known to require a refund
 */
public record PaymentCaptureCommand(
        Long paymentTransactionId,
        Instant providerPaidAt,
        boolean refundRequired
) {
    public PaymentCaptureCommand(Long paymentTransactionId, Instant providerPaidAt) {
        this(paymentTransactionId, providerPaidAt, false);
    }
}
