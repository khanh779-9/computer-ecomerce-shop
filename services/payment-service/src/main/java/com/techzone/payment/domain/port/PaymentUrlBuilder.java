package com.techzone.payment.domain.port;

import com.techzone.payment.domain.model.PaymentUrlRequest;

/** Builds a signed provider payment URL. */
public interface PaymentUrlBuilder {
    String build(PaymentUrlRequest request);
}
