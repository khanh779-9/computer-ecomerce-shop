package com.techzone.computer.modules.voucher.service;

import com.techzone.computer.modules.voucher.dto.VoucherUpsertRequest;
import com.techzone.computer.modules.voucher.dto.VoucherValidationResult;
import com.techzone.computer.modules.voucher.entity.Voucher;
import com.techzone.computer.modules.voucher.entity.VoucherRedemption;
import com.techzone.computer.modules.voucher.entity.VoucherRedemptionStatus;
import com.techzone.computer.modules.voucher.repository.VoucherRedemptionRepository;
import com.techzone.computer.modules.voucher.repository.VoucherRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigInteger;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
public class VoucherServiceImpl implements VoucherService {

    private static final List<VoucherRedemptionStatus> ACTIVE_REDEMPTIONS = List.of(
            VoucherRedemptionStatus.RESERVED,
            VoucherRedemptionStatus.USED
    );

    private final VoucherRepository voucherRepository;
    private final VoucherRedemptionRepository redemptionRepository;

    @Override
    @Transactional(readOnly = true)
    public List<Voucher> getActiveVouchers() {
        Instant now = Instant.now();
        return voucherRepository.findByIsActiveTrue().stream()
                .filter(v -> v.getStartsAt() == null || !v.getStartsAt().isAfter(now))
                .filter(v -> v.getExpiresAt() == null || v.getExpiresAt().isAfter(now))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Voucher> getAllVouchers() {
        return voucherRepository.findAllByOrderByCreatedAtDesc();
    }

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(value = "active_vouchers", allEntries = true)
    public Voucher create(VoucherUpsertRequest req) {
        String code = req.code().trim().toUpperCase();
        if (voucherRepository.existsByCodeIgnoreCase(code)) {
            throw new IllegalStateException("Mã voucher '" + code + "' đã tồn tại trong hệ thống");
        }

        Voucher voucher = new Voucher();
        applyUpsert(voucher, code, req);
        return voucherRepository.save(voucher);
    }

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(value = "active_vouchers", allEntries = true)
    public Voucher update(Long id, VoucherUpsertRequest req) {
        Voucher voucher = voucherRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy voucher ID: " + id));

        String code = req.code().trim().toUpperCase();
        if (!voucher.getCode().equalsIgnoreCase(code) && voucherRepository.existsByCodeIgnoreCase(code)) {
            throw new IllegalStateException("Mã voucher '" + code + "' đã tồn tại trong hệ thống");
        }
        applyUpsert(voucher, code, req);
        return voucherRepository.save(voucher);
    }

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(value = "active_vouchers", allEntries = true)
    public Voucher setActive(Long id, Boolean isActive) {
        Voucher voucher = voucherRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy voucher ID: " + id));
        voucher.setIsActive(Boolean.TRUE.equals(isActive));
        return voucherRepository.save(voucher);
    }

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(value = "active_vouchers", allEntries = true)
    public void delete(Long id) {
        Voucher voucher = voucherRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy voucher ID: " + id));
        // Keep voucher/redemption history for financial audit. DELETE is a
        // deactivation, not a destructive cascade of redemption records.
        voucher.setIsActive(false);
        voucherRepository.save(voucher);
    }

    private void applyUpsert(Voucher voucher, String code, VoucherUpsertRequest req) {
        voucher.setCode(code);
        voucher.setDescription(req.description().trim());
        voucher.setDiscountAmount(req.discountAmount() != null ? req.discountAmount() : 0L);
        voucher.setDiscountPercent(req.discountPercent() != null ? req.discountPercent() : 0);
        voucher.setMinOrderAmount(req.minOrderAmount() != null ? req.minOrderAmount() : 0L);
        voucher.setIsFreeShip(Boolean.TRUE.equals(req.isFreeShip()));
        voucher.setStartsAt(req.startsAt());
        voucher.setExpiresAt(req.expiresAt());
        voucher.setMaxUsage(req.maxUsage());
        voucher.setMaxUsagePerCustomer(req.maxUsagePerCustomer());
        if (req.isActive() != null) {
            voucher.setIsActive(req.isActive());
        } else if (voucher.getIsActive() == null) {
            voucher.setIsActive(true);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public VoucherValidationResult validate(String code, Long orderAmount) {
        if (code == null || code.isBlank()) {
            return invalid("Vui lòng nhập mã giảm giá");
        }

        long amount = orderAmount != null ? orderAmount : 0L;

        return voucherRepository.findByCodeIgnoreCaseAndIsActiveTrue(code.trim())
                .map(v -> validateVoucher(v, amount))
                .orElseGet(() -> invalid("Mã giảm giá không tồn tại hoặc đã hết hạn"));
    }

    @Override
    @Transactional
    public VoucherValidationResult reserve(String code, Long orderAmount, Long orderId, Long customerId) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập mã giảm giá");
        }
        if (orderId == null) {
            throw new IllegalArgumentException("Đơn hàng chưa được khởi tạo để giữ chỗ voucher");
        }

        Voucher voucher = voucherRepository.findByCodeIgnoreCaseForUpdate(code.trim())
                .orElseThrow(() -> new IllegalArgumentException("Mã giảm giá không tồn tại hoặc đã hết hạn"));

        VoucherValidationResult validation = validateVoucher(voucher, orderAmount != null ? orderAmount : 0L);
        if (!validation.isValid()) {
            throw new IllegalArgumentException(validation.getMessage());
        }

        long totalRedemptions = redemptionRepository.countByVoucherIdAndStatusIn(
                voucher.getId(), ACTIVE_REDEMPTIONS);
        if (voucher.getMaxUsage() != null && totalRedemptions >= voucher.getMaxUsage()) {
            throw new IllegalArgumentException("Mã giảm giá đã đạt giới hạn sử dụng");
        }

        if (customerId != null && voucher.getMaxUsagePerCustomer() != null) {
            long customerRedemptions = redemptionRepository.countByVoucherIdAndCustomerIdAndStatusIn(
                    voucher.getId(), customerId, ACTIVE_REDEMPTIONS);
            if (customerRedemptions >= voucher.getMaxUsagePerCustomer()) {
                throw new IllegalArgumentException("Bạn đã sử dụng mã giảm giá này quá số lần cho phép");
            }
        }

        VoucherRedemption redemption = VoucherRedemption.builder()
                .voucherId(voucher.getId())
                .orderId(orderId)
                .customerId(customerId)
                .voucherCode(voucher.getCode())
                .discountAmount(validation.getDiscountAmount())
                .status(VoucherRedemptionStatus.RESERVED)
                .reservedAt(Instant.now())
                .build();
        redemptionRepository.save(redemption);
        return validation;
    }

    @Override
    @Transactional
    public void markUsed(Long orderId) {
        if (orderId == null) {
            return;
        }
        VoucherRedemption redemption = redemptionRepository.findByOrderIdForUpdate(orderId).orElse(null);
        if (redemption == null || redemption.getStatus() == VoucherRedemptionStatus.USED) {
            return;
        }
        if (redemption.getStatus() == VoucherRedemptionStatus.RELEASED) {
            throw new IllegalStateException("Voucher của đơn hàng đã được giải phóng");
        }

        Voucher voucher = voucherRepository.findByIdForUpdate(redemption.getVoucherId())
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy voucher đã giữ chỗ"));
        redemption.setStatus(VoucherRedemptionStatus.USED);
        redemption.setUsedAt(Instant.now());
        voucher.setUsedCount((voucher.getUsedCount() != null ? voucher.getUsedCount() : 0) + 1);
        voucherRepository.save(voucher);
        redemptionRepository.save(redemption);
    }

    @Override
    @Transactional
    public void release(Long orderId) {
        if (orderId == null) {
            return;
        }
        VoucherRedemption redemption = redemptionRepository.findByOrderIdForUpdate(orderId).orElse(null);
        if (redemption == null || redemption.getStatus() != VoucherRedemptionStatus.RESERVED) {
            return;
        }
        redemption.setStatus(VoucherRedemptionStatus.RELEASED);
        redemption.setReleasedAt(Instant.now());
        redemptionRepository.save(redemption);
    }

    private VoucherValidationResult validateVoucher(Voucher voucher, long amount) {
        Instant now = Instant.now();
        if (!Boolean.TRUE.equals(voucher.getIsActive())) {
            return invalid("Mã giảm giá không tồn tại hoặc đã hết hạn");
        }
        if (voucher.getStartsAt() != null && voucher.getStartsAt().isAfter(now)) {
            return invalid("Mã giảm giá chưa đến thời gian sử dụng");
        }
        if (voucher.getExpiresAt() != null && !voucher.getExpiresAt().isAfter(now)) {
            return invalid("Mã giảm giá không tồn tại hoặc đã hết hạn");
        }
        if (amount < voucher.getMinOrderAmount()) {
            return invalid("Đơn hàng tối thiểu " + voucher.getMinOrderAmount() + "đ để áp dụng mã này");
        }
        if (voucher.getMaxUsage() != null) {
            long used = redemptionRepository.countByVoucherIdAndStatusIn(voucher.getId(), ACTIVE_REDEMPTIONS);
            if (used >= voucher.getMaxUsage()) {
                return invalid("Mã giảm giá đã đạt giới hạn sử dụng");
            }
        }

        return VoucherValidationResult.builder()
                .valid(true)
                .code(voucher.getCode())
                .description(voucher.getDescription())
                .discountAmount(calculateDiscount(voucher, amount))
                .isFreeShip(Boolean.TRUE.equals(voucher.getIsFreeShip()))
                .message("Áp dụng mã giảm giá thành công!")
                .build();
    }

    private long calculateDiscount(Voucher voucher, long orderAmount) {
        long discount = voucher.getDiscountAmount() != null ? voucher.getDiscountAmount() : 0L;
        if (voucher.getDiscountPercent() != null && voucher.getDiscountPercent() > 0) {
            long percentDiscount = BigInteger.valueOf(Math.max(0L, orderAmount))
                    .multiply(BigInteger.valueOf(voucher.getDiscountPercent()))
                    .divide(BigInteger.valueOf(100L))
                    .min(BigInteger.valueOf(Long.MAX_VALUE))
                    .longValueExact();
            discount = Math.max(discount, percentDiscount);
        }
        return Math.min(discount, orderAmount);
    }

    private VoucherValidationResult invalid(String message) {
        return VoucherValidationResult.builder()
                .valid(false)
                .message(message)
                .build();
    }
}
