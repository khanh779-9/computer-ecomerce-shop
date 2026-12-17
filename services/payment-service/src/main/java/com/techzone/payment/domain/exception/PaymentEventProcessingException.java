package com.techzone.payment.domain.exception;

public class PaymentEventProcessingException extends RuntimeException {
    public PaymentEventProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
