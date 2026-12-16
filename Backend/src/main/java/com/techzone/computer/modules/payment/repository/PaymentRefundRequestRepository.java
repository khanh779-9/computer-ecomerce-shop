package com.techzone.computer.modules.payment.repository;

import com.techzone.computer.modules.payment.entity.PaymentRefundRequest;
import com.techzone.computer.modules.payment.entity.PaymentRefundStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PaymentRefundRequestRepository extends JpaRepository<PaymentRefundRequest, Long> {

    Optional<PaymentRefundRequest> findByPaymentTransactionId(Long paymentTransactionId);

    List<PaymentRefundRequest> findByStatusOrderByRequestedAtAsc(PaymentRefundStatus status);

    /** Serializes refund creation for one captured transaction. */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:lockKey, 0))", nativeQuery = true)
    Integer acquireTransactionLock(@Param("lockKey") String lockKey);
}
