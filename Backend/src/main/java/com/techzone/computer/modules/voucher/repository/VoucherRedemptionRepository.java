package com.techzone.computer.modules.voucher.repository;

import com.techzone.computer.modules.voucher.entity.VoucherRedemption;
import com.techzone.computer.modules.voucher.entity.VoucherRedemptionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface VoucherRedemptionRepository extends JpaRepository<VoucherRedemption, Long> {
    Optional<VoucherRedemption> findByOrderId(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM VoucherRedemption r WHERE r.orderId = :orderId")
    Optional<VoucherRedemption> findByOrderIdForUpdate(@Param("orderId") Long orderId);

    long countByVoucherIdAndCustomerIdAndStatusIn(
            Long voucherId,
            Long customerId,
            Collection<VoucherRedemptionStatus> statuses
    );

    long countByVoucherIdAndStatusIn(
            Long voucherId,
            Collection<VoucherRedemptionStatus> statuses
    );
}
