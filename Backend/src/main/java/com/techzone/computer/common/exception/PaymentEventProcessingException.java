package com.techzone.computer.common.exception;

/**
 * Signals an unexpected provider-event processing failure. The transaction
 * must roll back so VNPay can retry the event instead of observing a
 * half-applied ledger/outbox change.
 */
public class PaymentEventProcessingException extends RuntimeException {
    public PaymentEventProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
