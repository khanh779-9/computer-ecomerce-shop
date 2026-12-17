package com.techzone.payment.domain.repository;

import com.techzone.payment.domain.model.PageResult;
import com.techzone.payment.domain.model.PaymentRefundRequest;

import java.util.List;
import java.util.Optional;

public interface PaymentRefundRequestRepository {
    Optional<PaymentRefundRequest> findById(Long id);
    List<PaymentRefundRequest> findPending();
    PageResult<PaymentRefundRequest> findPage(String status, int page, int size);
    void insertPending(Long orderId, Long paymentTransactionId, String provider,
                       String providerReference, Long amount, String reason, java.time.Instant now);
}
