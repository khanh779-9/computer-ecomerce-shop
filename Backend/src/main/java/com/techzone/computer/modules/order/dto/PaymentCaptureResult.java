package com.techzone.computer.modules.order.dto;

/**
 * Result of applying a verified provider capture to an order.
 *
 * @param order current order snapshot
 * @param disposition how the capture affects the order/financial workflow
 */
public record PaymentCaptureResult(
        OrderResponse order,
        PaymentCaptureDisposition disposition
) {
    public enum PaymentCaptureDisposition {
        /** This transaction is the accepted capture for the order. */
        ACCEPTED,
        /** The order was cancelled/expired or the capture was late. */
        REFUND_REQUIRED,
        /** Another transaction already captured the order; this capture is extra. */
        DUPLICATE_CAPTURE
    }
}
