package com.techzone.payment.domain.port;

import com.techzone.payment.domain.model.OrderPaymentView;
import com.techzone.payment.domain.model.PaymentCaptureOutcome;

import java.time.Instant;
import java.util.Optional;

/** Service-to-service Order contract used by the VNPay flow. */
public interface OrderPaymentPort {
    Optional<OrderPaymentView> findOrderForPayment(Long orderId, Long customerId, String accessToken);
    Optional<OrderPaymentView> findOrderForPaymentLookup(Long orderId);
    PaymentCaptureOutcome capture(Long orderId, Long paymentTransactionId, Instant providerPaidAt,
                                  boolean previouslyRefundRequired);
}
