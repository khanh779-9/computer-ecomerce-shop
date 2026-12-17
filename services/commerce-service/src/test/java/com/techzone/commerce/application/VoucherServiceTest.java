package com.techzone.commerce.application;

import com.techzone.commerce.domain.model.Voucher;
import com.techzone.commerce.domain.model.VoucherRedemption;
import com.techzone.commerce.domain.model.VoucherValidation;
import com.techzone.commerce.domain.port.TransactionRunner;
import com.techzone.commerce.domain.repository.VoucherRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoucherServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

    @Mock
    private VoucherRepository vouchers;

    private VoucherService service;

    private final TransactionRunner directTransactions = new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };

    @BeforeEach
    void setUp() {
        service = new VoucherService(vouchers, directTransactions, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void validateUsesHigherOfFixedAndPercentDiscount() {
        when(vouchers.findByCodeActive("SAVE10")).thenReturn(Optional.of(voucher(
                1L, "SAVE10", 10_000L, 10, 0L, false, true, null)));

        VoucherValidation result = service.validate("SAVE10", 200_000L);

        assertTrue(result.valid());
        assertEquals(20_000L, result.discountAmount());
        assertEquals("SAVE10", result.code());
    }

    @Test
    void validateRejectsExpiredVoucher() {
        Voucher expired = new Voucher(2L, "OLD", "Old", 5_000L, 0, 0L, false, true,
                null, NOW.minusSeconds(1), null, null, 0, NOW.minusSeconds(100));
        when(vouchers.findByCodeActive("OLD")).thenReturn(Optional.of(expired));

        VoucherValidation result = service.validate("OLD", 100_000L);

        assertFalse(result.valid());
        assertEquals("Mã giảm giá không tồn tại hoặc đã hết hạn", result.message());
    }

    @Test
    void reserveRejectsWhenGlobalUsageLimitReached() {
        Voucher limited = new Voucher(3L, "LIMIT", "Limit", 5_000L, 0, 0L, false, true,
                null, null, 2, null, 2, NOW);
        when(vouchers.findByCodeForUpdate("LIMIT")).thenReturn(Optional.of(limited));
        when(vouchers.countActiveRedemptions(3L)).thenReturn(2L);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.reserve("LIMIT", 100_000L, 50L, 11L));
        assertEquals("Mã giảm giá đã đạt giới hạn sử dụng", error.getMessage());
        verify(vouchers, never()).insertRedemption(any(), any(), any(), any(), any(), any());
    }

    @Test
    void reserveRejectsPerCustomerLimit() {
        Voucher limited = new Voucher(4L, "ONCE", "Once", 5_000L, 0, 0L, false, true,
                null, null, null, 1, 0, NOW);
        when(vouchers.findByCodeForUpdate("ONCE")).thenReturn(Optional.of(limited));
        when(vouchers.countActiveRedemptions(4L)).thenReturn(0L);
        when(vouchers.countActiveCustomerRedemptions(4L, 11L)).thenReturn(1L);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.reserve("ONCE", 100_000L, 50L, 11L));
        assertEquals("Bạn đã sử dụng mã giảm giá này quá số lần cho phép", error.getMessage());
    }

    @Test
    void reserveCreatesRedemptionWhenValid() {
        Voucher voucher = new Voucher(5L, "OK", "Ok", 15_000L, 0, 0L, true, true,
                null, null, null, null, 0, NOW);
        when(vouchers.findByCodeForUpdate("OK")).thenReturn(Optional.of(voucher));
        when(vouchers.countActiveRedemptions(5L)).thenReturn(0L);

        VoucherValidation result = service.reserve("OK", 100_000L, 50L, 11L);

        assertTrue(result.valid());
        assertTrue(result.isFreeShip());
        verify(vouchers).insertRedemption(5L, 50L, 11L, "OK", 15_000L, NOW);
    }

    @Test
    void markUsedIsIdempotentWhenAlreadyUsed() {
        when(vouchers.findRedemptionByOrderIdForUpdate(50L)).thenReturn(Optional.of(
                new VoucherRedemption(9L, 5L, 50L, 11L, "OK", 15_000L, "USED", NOW, NOW, null)));

        service.markUsed(50L);

        verify(vouchers, never()).incrementUsedCount(any());
    }

    @Test
    void markUsedIncrementsUsedCountForReservedRedemption() {
        when(vouchers.findRedemptionByOrderIdForUpdate(50L)).thenReturn(Optional.of(
                new VoucherRedemption(9L, 5L, 50L, 11L, "OK", 15_000L, "RESERVED", NOW, null, null)));
        when(vouchers.findByIdForUpdate(5L)).thenReturn(Optional.of(voucher(
                5L, "OK", 15_000L, 0, 0L, true, true, null)));

        service.markUsed(50L);

        verify(vouchers).markRedemptionUsed(9L, NOW);
        verify(vouchers).incrementUsedCount(5L);
    }

    @Test
    void releaseOnlyReleasesReservedRedemption() {
        when(vouchers.findRedemptionByOrderIdForUpdate(50L)).thenReturn(Optional.of(
                new VoucherRedemption(9L, 5L, 50L, 11L, "OK", 15_000L, "USED", NOW, NOW, null)));

        service.release(50L);

        verify(vouchers, never()).markRedemptionReleased(any(), any());
    }

    private Voucher voucher(Long id, String code, Long fixed, Integer percent,
                            Long minOrder, boolean freeShip, boolean active, Instant unused) {
        return new Voucher(id, code, "Mô tả", fixed, percent, minOrder, freeShip, active,
                null, null, null, null, 0, NOW.minusSeconds(100));
    }
}
