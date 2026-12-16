package com.techzone.computer.common.exception;

/** Raised when the VNPay provider integration is not safely configured. */
public class PaymentProviderConfigurationException extends RuntimeException {
    public PaymentProviderConfigurationException(String message) {
        super(message);
    }
}
