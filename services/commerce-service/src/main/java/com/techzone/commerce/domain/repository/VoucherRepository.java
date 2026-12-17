package com.techzone.commerce.domain.repository;

import com.techzone.commerce.domain.model.Voucher;
import com.techzone.commerce.domain.model.VoucherRedemption;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface VoucherRepository {
    List<Voucher> findActive();
    List<Voucher> findAll();
    Optional<Voucher> findByCodeActive(String code);
    Optional<Voucher> findByCodeForUpdate(String code);
    Optional<Voucher> findById(Long id);
    Optional<Voucher> findByIdForUpdate(Long id);
    boolean existsByCode(String code);
    Voucher save(Voucher voucher);
    void incrementUsedCount(Long voucherId);
    long countActiveRedemptions(Long voucherId);
    long countActiveCustomerRedemptions(Long voucherId, Long customerId);
    void insertRedemption(Long voucherId, Long orderId, Long customerId, String code,
                          Long discountAmount, Instant reservedAt);
    Optional<VoucherRedemption> findRedemptionByOrderIdForUpdate(Long orderId);
    void markRedemptionUsed(Long redemptionId, Instant usedAt);
    void markRedemptionReleased(Long redemptionId, Instant releasedAt);
}
