package com.techzone.payment.domain.model;

import java.time.Instant;

public record OrderPaymentView(
        Long id,
        Long customerId,
        String status,
        String paymentMethod,
        Long total,
        Instant paymentDeadlineAt
) {
}
