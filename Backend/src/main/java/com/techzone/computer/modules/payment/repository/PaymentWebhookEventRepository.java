package com.techzone.computer.modules.payment.repository;

import com.techzone.computer.modules.payment.entity.PaymentWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PaymentWebhookEventRepository extends JpaRepository<PaymentWebhookEvent, Long> {
    Optional<PaymentWebhookEvent> findByEventKey(String eventKey);

    /**
     * Closes the check-then-insert race between concurrent callback/IPN
     * deliveries. The unique event key remains the final database guard.
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:lockKey, 0))", nativeQuery = true)
    Integer acquireEventLock(@Param("lockKey") String lockKey);
}
