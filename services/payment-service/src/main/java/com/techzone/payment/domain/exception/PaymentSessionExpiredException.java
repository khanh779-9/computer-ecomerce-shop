package com.techzone.payment.domain.exception;

public class PaymentSessionExpiredException extends RuntimeException {
    public PaymentSessionExpiredException(String message) {
        super(message);
    }
}
