package com.techzone.payment.domain.repository;

import com.techzone.payment.domain.model.PageResult;
import com.techzone.payment.domain.model.PaymentTransaction;

import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository {
    Optional<PaymentTransaction> findById(Long id);
    List<PaymentTransaction> findByOrderId(Long orderId);
    PageResult<PaymentTransaction> findPage(String status, int page, int size);
    Optional<PaymentTransaction> findByProviderAndProviderReference(String provider, String providerReference);
    Optional<PaymentTransaction> findByOrderIdAndIdempotencyKey(Long orderId, String idempotencyKey);
    Optional<PaymentTransaction> findByIdForUpdate(Long id);
    PaymentTransaction insert(PaymentTransaction transaction);
    PaymentTransaction update(PaymentTransaction transaction);
    void acquireIdempotencyLock(String lockKey);
    void acquireProviderReferenceLock(String lockKey);
}
