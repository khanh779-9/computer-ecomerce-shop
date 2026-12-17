package com.techzone.orders.domain.model;

/** Result of applying a provider payment capture to an order. */
public record PaymentCaptureResult(Order order, String disposition) {

    public static final String ACCEPTED = "ACCEPTED";
    public static final String DUPLICATE_CAPTURE = "DUPLICATE_CAPTURE";
    public static final String REFUND_REQUIRED = "REFUND_REQUIRED";
}
