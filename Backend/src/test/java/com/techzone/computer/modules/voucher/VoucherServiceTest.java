package com.techzone.computer.modules.voucher;

import com.techzone.computer.modules.voucher.entity.Voucher;
import com.techzone.computer.modules.voucher.entity.VoucherRedemption;
import com.techzone.computer.modules.voucher.entity.VoucherRedemptionStatus;
import com.techzone.computer.modules.voucher.repository.VoucherRedemptionRepository;
import com.techzone.computer.modules.voucher.repository.VoucherRepository;
import com.techzone.computer.modules.voucher.service.VoucherServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VoucherServiceTest {

    @Mock
    private VoucherRepository voucherRepository;

    @Mock
    private VoucherRedemptionRepository redemptionRepository;

    private VoucherServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new VoucherServiceImpl(voucherRepository, redemptionRepository);
    }

    @Test
    void validateRejectsBlankCode() {
        var result = service.validate("  ", 100000L);

        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("nhập mã"));
    }

    @Test
    void validateRejectsMissingVoucher() {
        when(voucherRepository.findByCodeIgnoreCaseAndIsActiveTrue("missing"))
                .thenReturn(Optional.empty());

        var result = service.validate(" missing ", 100000L);

        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("không tồn tại"));
    }

    @Test
    void validateRejectsOrderBelowMinimum() {
        Voucher voucher = voucher(100000L, 10, 500000L, false);
        when(voucherRepository.findByCodeIgnoreCaseAndIsActiveTrue("SAVE10"))
                .thenReturn(Optional.of(voucher));

        var result = service.validate("SAVE10", 499999L);

        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("500000"));
    }

    @Test
    void validateUsesPercentageDiscountAndFreeShipping() {
        Voucher voucher = voucher(0L, 10, 0L, true);
        voucher.setCode("SAVE10");
        when(voucherRepository.findByCodeIgnoreCaseAndIsActiveTrue("save10"))
                .thenReturn(Optional.of(voucher));

        var result = service.validate("save10", 500000L);

        assertTrue(result.isValid());
        assertEquals(50000L, result.getDiscountAmount());
        assertTrue(result.getIsFreeShip());
    }

    @Test
    void validateCapsDiscountAtOrderAmount() {
        Voucher voucher = voucher(1000000L, 0, 0L, false);
        voucher.setCode("BIG");
        when(voucherRepository.findByCodeIgnoreCaseAndIsActiveTrue("BIG"))
                .thenReturn(Optional.of(voucher));

        var result = service.validate("BIG", 300000L);

        assertTrue(result.isValid());
        assertEquals(300000L, result.getDiscountAmount());
    }

    @Test
    void percentageDiscountDoesNotOverflowForLargeOrderAmount() {
        Voucher voucher = voucher(0L, 100, 0L, false);
        voucher.setCode("HUGE");
        when(voucherRepository.findByCodeIgnoreCaseAndIsActiveTrue("HUGE"))
                .thenReturn(Optional.of(voucher));

        var result = service.validate("HUGE", Long.MAX_VALUE);

        assertTrue(result.isValid());
        assertEquals(Long.MAX_VALUE, result.getDiscountAmount());
    }

    @Test
    void reserveRejectsVoucherAtGlobalUsageLimit() {
        Voucher voucher = voucher(10000L, 0, 0L, false);
        voucher.setId(5L);
        voucher.setMaxUsage(1);
        when(voucherRepository.findByCodeIgnoreCaseForUpdate("SAVE10"))
                .thenReturn(Optional.of(voucher));
        when(redemptionRepository.countByVoucherIdAndStatusIn(eq(5L), any()))
                .thenReturn(1L);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.reserve("SAVE10", 100000L, 50L, 7L)
        );

        assertTrue(error.getMessage().contains("giới hạn sử dụng"));
        verify(redemptionRepository, never()).save(any());
    }

    @Test
    void deleteDeactivatesVoucherAndPreservesAuditHistory() {
        Voucher voucher = voucher(10000L, 0, 0L, false);
        voucher.setId(5L);
        when(voucherRepository.findById(5L)).thenReturn(Optional.of(voucher));

        service.delete(5L);

        assertFalse(voucher.getIsActive());
        verify(voucherRepository).save(voucher);
        verify(voucherRepository, never()).deleteById(anyLong());
    }

    @Test
    void markUsedConsumesReservationOnce() {
        VoucherRedemption redemption = VoucherRedemption.builder()
                .id(9L)
                .voucherId(5L)
                .orderId(50L)
                .status(VoucherRedemptionStatus.RESERVED)
                .build();
        Voucher voucher = voucher(10000L, 0, 0L, false);
        voucher.setId(5L);
        when(redemptionRepository.findByOrderIdForUpdate(50L))
                .thenReturn(Optional.of(redemption));
        when(voucherRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(voucher));

        service.markUsed(50L);

        assertEquals(VoucherRedemptionStatus.USED, redemption.getStatus());
        assertEquals(1, voucher.getUsedCount());
        verify(redemptionRepository).save(redemption);
    }

    @Test
    void releaseChangesReservationToReleased() {
        VoucherRedemption redemption = VoucherRedemption.builder()
                .id(9L)
                .voucherId(5L)
                .orderId(50L)
                .status(VoucherRedemptionStatus.RESERVED)
                .build();
        when(redemptionRepository.findByOrderIdForUpdate(50L))
                .thenReturn(Optional.of(redemption));

        service.release(50L);

        assertEquals(VoucherRedemptionStatus.RELEASED, redemption.getStatus());
        verify(redemptionRepository).save(redemption);
    }

    private Voucher voucher(Long discountAmount, Integer discountPercent,
                            Long minOrderAmount, boolean freeShipping) {
        Voucher voucher = new Voucher();
        voucher.setCode("SAVE10");
        voucher.setDescription("Test voucher");
        voucher.setDiscountAmount(discountAmount);
        voucher.setDiscountPercent(discountPercent);
        voucher.setMinOrderAmount(minOrderAmount);
        voucher.setIsFreeShip(freeShipping);
        voucher.setIsActive(true);
        voucher.setUsedCount(0);
        return voucher;
    }
}
