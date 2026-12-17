package com.techzone.commerce.application;

import com.techzone.commerce.domain.model.Voucher;
import com.techzone.commerce.domain.model.VoucherRedemption;
import com.techzone.commerce.domain.model.VoucherValidation;
import com.techzone.commerce.domain.port.TransactionRunner;
import com.techzone.commerce.domain.repository.VoucherRepository;

import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;

public class VoucherService {

    private static final List<String> ACTIVE_REDEMPTION_STATUSES = List.of("RESERVED", "USED");

    private final VoucherRepository voucherRepository;
    private final TransactionRunner transactions;
    private final Clock clock;

    public VoucherService(VoucherRepository voucherRepository, TransactionRunner transactions, Clock clock) {
        this.voucherRepository = voucherRepository;
        this.transactions = transactions;
        this.clock = clock;
    }

    public List<Voucher> getActiveVouchers() {
        Instant now = clock.instant();
        return voucherRepository.findActive().stream()
                .filter(v -> v.startsAt() == null || !v.startsAt().isAfter(now))
                .filter(v -> v.expiresAt() == null || v.expiresAt().isAfter(now))
                .toList();
    }

    public List<Voucher> getAllVouchers() {
        return voucherRepository.findAll();
    }

    public Voucher create(String code, String description, Long discountAmount, Integer discountPercent,
                          Long minOrderAmount, Boolean isFreeShip, Boolean isActive,
                          Instant startsAt, Instant expiresAt, Integer maxUsage, Integer maxUsagePerCustomer) {
        return transactions.inTransaction(() -> {
            String normalized = code.trim().toUpperCase();
            if (voucherRepository.existsByCode(normalized)) {
                throw new IllegalStateException("Mã voucher '" + normalized + "' đã tồn tại trong hệ thống");
            }
            Voucher voucher = new Voucher(
                    null, normalized, description.trim(),
                    discountAmount != null ? discountAmount : 0L,
                    discountPercent != null ? discountPercent : 0,
                    minOrderAmount != null ? minOrderAmount : 0L,
                    Boolean.TRUE.equals(isFreeShip),
                    isActive != null ? isActive : true,
                    startsAt, expiresAt, maxUsage, maxUsagePerCustomer,
                    0, clock.instant()
            );
            return voucherRepository.save(voucher);
        });
    }

    public Voucher update(Long id, String code, String description, Long discountAmount, Integer discountPercent,
                          Long minOrderAmount, Boolean isFreeShip, Boolean isActive,
                          Instant startsAt, Instant expiresAt, Integer maxUsage, Integer maxUsagePerCustomer) {
        return transactions.inTransaction(() -> {
            Voucher existing = voucherRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy voucher ID: " + id));
            String normalized = code.trim().toUpperCase();
            if (!existing.code().equalsIgnoreCase(normalized)
                    && voucherRepository.existsByCode(normalized)) {
                throw new IllegalStateException("Mã voucher '" + normalized + "' đã tồn tại trong hệ thống");
            }
            Voucher updated = new Voucher(
                    existing.id(), normalized, description.trim(),
                    discountAmount != null ? discountAmount : 0L,
                    discountPercent != null ? discountPercent : 0,
                    minOrderAmount != null ? minOrderAmount : 0L,
                    Boolean.TRUE.equals(isFreeShip),
                    isActive != null ? isActive : Boolean.TRUE.equals(existing.isActive()),
                    startsAt, expiresAt, maxUsage, maxUsagePerCustomer,
                    existing.usedCount() != null ? existing.usedCount() : 0,
                    existing.createdAt()
            );
            return voucherRepository.save(updated);
        });
    }

    public Voucher setActive(Long id, Boolean isActive) {
        return transactions.inTransaction(() -> {
            Voucher existing = voucherRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy voucher ID: " + id));
            return voucherRepository.save(new Voucher(
                    existing.id(), existing.code(), existing.description(),
                    existing.discountAmount(), existing.discountPercent(),
                    existing.minOrderAmount(), existing.isFreeShip(),
                    Boolean.TRUE.equals(isActive), existing.startsAt(), existing.expiresAt(),
                    existing.maxUsage(), existing.maxUsagePerCustomer(),
                    existing.usedCount(), existing.createdAt()
            ));
        });
    }

    public void delete(Long id) {
        transactions.inTransaction(() -> {
            Voucher existing = voucherRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy voucher ID: " + id));
            voucherRepository.save(new Voucher(
                    existing.id(), existing.code(), existing.description(),
                    existing.discountAmount(), existing.discountPercent(),
                    existing.minOrderAmount(), existing.isFreeShip(),
                    false, existing.startsAt(), existing.expiresAt(),
                    existing.maxUsage(), existing.maxUsagePerCustomer(),
                    existing.usedCount(), existing.createdAt()
            ));
            return null;
        });
    }

    public VoucherValidation validate(String code, Long orderAmount) {
        if (code == null || code.isBlank()) {
            return VoucherValidation.invalid("Vui lòng nhập mã giảm giá");
        }
        long amount = orderAmount != null ? orderAmount : 0L;
        return voucherRepository.findByCodeActive(code.trim())
                .map(v -> validateVoucher(v, amount))
                .orElseGet(() -> VoucherValidation.invalid("Mã giảm giá không tồn tại hoặc đã hết hạn"));
    }

    public VoucherValidation reserve(String code, Long orderAmount, Long orderId, Long customerId) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập mã giảm giá");
        }
        if (orderId == null) {
            throw new IllegalArgumentException("Đơn hàng chưa được khởi tạo để giữ chỗ voucher");
        }
        return transactions.inTransaction(() -> {
            Voucher voucher = voucherRepository.findByCodeForUpdate(code.trim())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Mã giảm giá không tồn tại hoặc đã hết hạn"));

            VoucherValidation validation = validateVoucher(voucher, orderAmount != null ? orderAmount : 0L);
            if (!validation.valid()) {
                throw new IllegalArgumentException(validation.message());
            }

            long totalRedemptions = voucherRepository.countActiveRedemptions(voucher.id());
            if (voucher.maxUsage() != null && totalRedemptions >= voucher.maxUsage()) {
                throw new IllegalArgumentException("Mã giảm giá đã đạt giới hạn sử dụng");
            }
            if (customerId != null && voucher.maxUsagePerCustomer() != null) {
                long customerRedemptions = voucherRepository.countActiveCustomerRedemptions(
                        voucher.id(), customerId);
                if (customerRedemptions >= voucher.maxUsagePerCustomer()) {
                    throw new IllegalArgumentException(
                            "Bạn đã sử dụng mã giảm giá này quá số lần cho phép");
                }
            }

            voucherRepository.insertRedemption(
                    voucher.id(), orderId, customerId, voucher.code(),
                    validation.discountAmount(), clock.instant());
            return validation;
        });
    }

    public void markUsed(Long orderId) {
        if (orderId == null) {
            return;
        }
        transactions.inTransaction(() -> {
            VoucherRedemption redemption = voucherRepository
                    .findRedemptionByOrderIdForUpdate(orderId).orElse(null);
            if (redemption == null || "USED".equals(redemption.status())) {
                return null;
            }
            if ("RELEASED".equals(redemption.status())) {
                throw new IllegalStateException("Voucher của đơn hàng đã được giải phóng");
            }
            voucherRepository.findByIdForUpdate(redemption.voucherId())
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy voucher đã giữ chỗ"));
            voucherRepository.markRedemptionUsed(redemption.id(), clock.instant());
            voucherRepository.incrementUsedCount(redemption.voucherId());
            return null;
        });
    }

    public void release(Long orderId) {
        if (orderId == null) {
            return;
        }
        transactions.inTransaction(() -> {
            VoucherRedemption redemption = voucherRepository
                    .findRedemptionByOrderIdForUpdate(orderId).orElse(null);
            if (redemption == null || !"RESERVED".equals(redemption.status())) {
                return null;
            }
            voucherRepository.markRedemptionReleased(redemption.id(), clock.instant());
            return null;
        });
    }

    private VoucherValidation validateVoucher(Voucher voucher, long amount) {
        Instant now = clock.instant();
        if (!Boolean.TRUE.equals(voucher.isActive())) {
            return VoucherValidation.invalid("Mã giảm giá không tồn tại hoặc đã hết hạn");
        }
        if (voucher.startsAt() != null && voucher.startsAt().isAfter(now)) {
            return VoucherValidation.invalid("Mã giảm giá chưa đến thời gian sử dụng");
        }
        if (voucher.expiresAt() != null && !voucher.expiresAt().isAfter(now)) {
            return VoucherValidation.invalid("Mã giảm giá không tồn tại hoặc đã hết hạn");
        }
        if (amount < voucher.minOrderAmount()) {
            return VoucherValidation.invalid(
                    "Đơn hàng tối thiểu " + voucher.minOrderAmount() + "đ để áp dụng mã này");
        }
        if (voucher.maxUsage() != null) {
            long used = voucherRepository.countActiveRedemptions(voucher.id());
            if (used >= voucher.maxUsage()) {
                return VoucherValidation.invalid("Mã giảm giá đã đạt giới hạn sử dụng");
            }
        }
        return new VoucherValidation(
                true,
                voucher.code(),
                voucher.description(),
                calculateDiscount(voucher, amount),
                Boolean.TRUE.equals(voucher.isFreeShip()),
                "Áp dụng mã giảm giá thành công!"
        );
    }

    private long calculateDiscount(Voucher voucher, long orderAmount) {
        long discount = voucher.discountAmount() != null ? voucher.discountAmount() : 0L;
        if (voucher.discountPercent() != null && voucher.discountPercent() > 0) {
            long percentDiscount = BigInteger.valueOf(Math.max(0L, orderAmount))
                    .multiply(BigInteger.valueOf(voucher.discountPercent()))
                    .divide(BigInteger.valueOf(100L))
                    .min(BigInteger.valueOf(Long.MAX_VALUE))
                    .longValueExact();
            discount = Math.max(discount, percentDiscount);
        }
        return Math.min(discount, orderAmount);
    }
}
