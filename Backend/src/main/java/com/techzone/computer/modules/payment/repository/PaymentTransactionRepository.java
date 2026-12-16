package com.techzone.computer.modules.payment.repository;

import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.entity.PaymentTransactionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {
    Optional<PaymentTransaction> findByProviderAndProviderReference(String provider, String providerReference);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p FROM PaymentTransaction p
             WHERE p.provider = :provider
               AND p.providerReference = :providerReference
            """)
    Optional<PaymentTransaction> findByProviderAndProviderReferenceForUpdate(
            @Param("provider") String provider,
            @Param("providerReference") String providerReference
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentTransaction p WHERE p.id = :id")
    Optional<PaymentTransaction> findByIdForUpdate(@Param("id") Long id);

    Optional<PaymentTransaction> findByOrderIdAndIdempotencyKey(Long orderId, String idempotencyKey);

    Optional<PaymentTransaction> findFirstByOrderIdAndStatusInOrderByIdAsc(
            Long orderId,
            List<PaymentTransactionStatus> statuses);

    Optional<PaymentTransaction> findByProviderAndProviderTransactionNo(
            String provider,
            String providerTransactionNo
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<PaymentTransaction> findAllByOrderId(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p FROM PaymentTransaction p
             WHERE p.orderId = :orderId
               AND p.status IN :statuses
             ORDER BY p.id
            """)
    List<PaymentTransaction> findAllByOrderIdAndStatusIn(
            @Param("orderId") Long orderId,
            @Param("statuses") List<PaymentTransactionStatus> statuses);

    /**
     * Finds captures that are not yet reconciled with an accepted order
     * capture and do not already have a durable refund work item.
     */
    @Query(value = """
            SELECT pt.*
              FROM payment_transactions pt
             WHERE pt.status IN ('SUCCEEDED', 'REFUND_REQUIRED')
               AND NOT EXISTS (
                   SELECT 1
                     FROM orders o
                    WHERE o.id = pt.order_id
                      AND o.captured_payment_transaction_id = pt.id
               )
               AND NOT EXISTS (
                   SELECT 1
                     FROM payment_refund_requests prr
                    WHERE prr.payment_transaction_id = pt.id
               )
             ORDER BY pt.id
             LIMIT :batchSize
            """, nativeQuery = true)
    List<PaymentTransaction> findReconciliationCandidates(@Param("batchSize") int batchSize);

    /**
     * Serializes creation of a payment session for one order/idempotency key.
     * The unique index remains the database-level safety net.
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:lockKey, 0))", nativeQuery = true)
    Integer acquireIdempotencyLock(@Param("lockKey") String lockKey);

    /**
     * Serializes all provider callbacks for one provider reference, including
     * callbacks whose event keys differ (for example success and late failure).
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:lockKey, 0))", nativeQuery = true)
    Integer acquireProviderReferenceLock(@Param("lockKey") String lockKey);
}
