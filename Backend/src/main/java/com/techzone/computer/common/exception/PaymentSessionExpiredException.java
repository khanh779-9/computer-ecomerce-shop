package com.techzone.computer.common.exception;

/**
 * Signals that a payment session expired. The ledger transition to EXPIRED
 * must survive the error response, so the transaction deliberately does not
 * roll back for this exception type.
 */
public class PaymentSessionExpiredException extends RuntimeException {
    public PaymentSessionExpiredException(String message) {
        super(message);
    }
}
