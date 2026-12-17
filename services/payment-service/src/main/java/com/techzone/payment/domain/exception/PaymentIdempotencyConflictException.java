package com.techzone.payment.domain.exception;

public class PaymentIdempotencyConflictException extends RuntimeException {
    public PaymentIdempotencyConflictException(String message) {
        super(message);
    }
}
