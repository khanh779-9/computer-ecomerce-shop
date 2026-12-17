package com.techzone.payment.domain.repository;

import com.techzone.payment.domain.model.PageResult;
import com.techzone.payment.domain.model.PaymentWebhookEvent;

import java.util.Optional;

public interface PaymentWebhookEventRepository {
    Optional<PaymentWebhookEvent> findById(Long id);
    PageResult<PaymentWebhookEvent> findPage(String status, int page, int size);
    void acquireEventLock(String lockKey);
    Optional<PaymentWebhookEvent> findByEventKey(String eventKey);
    PaymentWebhookEvent insert(PaymentWebhookEvent event);
    PaymentWebhookEvent update(PaymentWebhookEvent event);
}
