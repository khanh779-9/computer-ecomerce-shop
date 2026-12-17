package com.techzone.payment.domain.model;

public record PaymentCaptureOutcome(String disposition) {
    public static final String ACCEPTED = "ACCEPTED";
    public static final String DUPLICATE_CAPTURE = "DUPLICATE_CAPTURE";
    public static final String REFUND_REQUIRED = "REFUND_REQUIRED";

    public boolean accepted() {
        return ACCEPTED.equals(disposition);
    }
}
