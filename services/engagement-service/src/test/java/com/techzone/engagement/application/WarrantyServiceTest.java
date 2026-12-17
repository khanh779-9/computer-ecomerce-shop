package com.techzone.engagement.application;

import com.techzone.engagement.domain.model.AdminWarrantyRow;
import com.techzone.engagement.domain.model.CustomerSnapshot;
import com.techzone.engagement.domain.model.ProductSnapshot;
import com.techzone.engagement.domain.model.RepairEvent;
import com.techzone.engagement.domain.model.SerialView;
import com.techzone.engagement.domain.model.Warranty;
import com.techzone.engagement.domain.model.WarrantyClaim;
import com.techzone.engagement.domain.model.WarrantyLookupItem;
import com.techzone.engagement.domain.port.TransactionRunner;
import com.techzone.engagement.domain.repository.SnapshotRepository;
import com.techzone.engagement.domain.repository.WarrantyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WarrantyServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

    @Mock
    private WarrantyRepository repository;
    @Mock
    private SnapshotRepository snapshots;

    private WarrantyService service;

    private final TransactionRunner direct = new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };

    @BeforeEach
    void setUp() {
        service = new WarrantyService(repository, snapshots, direct,
                Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(repository.insertClaim(anyLong(), anyString(), anyString(), anyString(), any()))
                .thenReturn(50L);
        lenient().when(repository.insertRepairEvent(anyLong(), anyInt(), anyString(), any(), any(), anyBoolean()))
                .thenReturn(1L);
        lenient().when(repository.findEventsByClaimIds(any())).thenReturn(List.of(new RepairEvent(
                1L, 50L, 1, "Tiếp nhận thiết bị", "Mô tả", NOW, false)));
    }

    @Test
    void blankLookupReturnsEmpty() {
        assertTrue(service.lookup("   ").isEmpty());
    }

    @Test
    void createClaimRejectsSerialOwnedByAnotherCustomer() {
        when(repository.findSerialByNumber("SN-1"))
                .thenReturn(Optional.of(serial(1L, 99L)));
        when(snapshots.findCustomerById(11L))
                .thenReturn(Optional.of(new CustomerSnapshot(11L, "A", "a@example.com", "090")));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.createClaim(11L, "SN-1", "Lỗi nguồn"));
        assertTrue(error.getMessage().contains("Serial này không thuộc tài khoản của bạn"));
        verify(repository, never()).insertClaim(any(), any(), any(), any(), any());
    }

    @Test
    void createClaimRejectsExpiredWarranty() {
        when(repository.findSerialByNumber("SN-1")).thenReturn(Optional.of(serial(1L, 11L)));
        when(snapshots.findCustomerById(11L))
                .thenReturn(Optional.of(new CustomerSnapshot(11L, "A", "a@example.com", "090")));
        when(repository.findWarrantyBySerialId(1L)).thenReturn(Optional.of(warranty(
                10L, 1L, NOW.minus(Duration.ofDays(400)), NOW.minus(Duration.ofDays(1)), "ACTIVE")));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.createClaim(11L, "SN-1", "Lỗi nguồn"));
        assertTrue(error.getMessage().contains("Sản phẩm đã hết hạn bảo hành"));
    }

    @Test
    void createClaimRejectsOpenClaim() {
        when(repository.findSerialByNumber("SN-1")).thenReturn(Optional.of(serial(1L, 11L)));
        when(snapshots.findCustomerById(11L))
                .thenReturn(Optional.of(new CustomerSnapshot(11L, "A", "a@example.com", "090")));
        when(repository.findWarrantyBySerialId(1L)).thenReturn(Optional.of(warranty(
                10L, 1L, NOW.minus(Duration.ofDays(30)), NOW.plus(Duration.ofDays(300)), "ACTIVE")));
        when(repository.findClaimsByWarrantyIds(List.of(10L))).thenReturn(List.of(
                new WarrantyClaim(40L, 10L, "RMA-2026-0001", "Lỗi cũ", "REPAIRING", NOW, null)));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.createClaim(11L, "SN-1", "Lỗi nguồn"));
        assertTrue(error.getMessage().contains("chưa hoàn tất"));
    }

    @Test
    void createClaimCreatesRmaFirstRepairEventAndMovesWarrantyInRepair() {
        when(repository.findSerialByNumber("SN-1")).thenReturn(Optional.of(serial(1L, 11L)));
        when(snapshots.findCustomerById(11L))
                .thenReturn(Optional.of(new CustomerSnapshot(11L, "A", "a@example.com", "090")));
        when(repository.findWarrantyBySerialId(1L)).thenReturn(Optional.of(warranty(
                10L, 1L, NOW.minus(Duration.ofDays(30)), NOW.plus(Duration.ofDays(300)), "ACTIVE")));
        when(repository.findClaimsByWarrantyIds(List.of(10L))).thenReturn(List.of());
        when(repository.existsByRmaCode(anyString())).thenReturn(false);

        WarrantyLookupItem item = service.createClaim(11L, "SN-1", "  Lỗi nguồn  ");

        assertEquals("SN-1", item.serialNumber());
        assertEquals("IN_REPAIR", item.status());
        assertEquals("RECEIVED", item.claimStatus());
        assertEquals("Lỗi nguồn", item.repairIssue());
        assertTrue(item.rmaCode().startsWith("RMA-2026-"));
        assertEquals(1, item.repairTimeline().size());
        verify(repository).updateWarrantyStatus(10L, "IN_REPAIR", NOW);
        verify(repository).insertClaim(eq(10L), anyString(), eq("Lỗi nguồn"), eq("RECEIVED"), eq(NOW));
        verify(repository).insertRepairEvent(eq(50L), eq(1), eq("Tiếp nhận thiết bị"), anyString(), eq(NOW), eq(false));
    }

    @Test
    void adminRegisterSerialCreatesSerialAndTwelveMonthWarranty() {
        when(repository.existsBySerialNumber("SN-NEW")).thenReturn(false);
        when(snapshots.findProduct(7L)).thenReturn(Optional.of(
                new ProductSnapshot(7L, "Laptop 7", "Dell", "Laptop")));
        when(snapshots.findCustomerByEmail("a@example.com")).thenReturn(Optional.of(
                new CustomerSnapshot(11L, "A", "a@example.com", "090")));
        when(repository.insertSerial(7L, "SN-NEW", 100L, 11L, NOW, NOW)).thenReturn(1L);
        when(repository.insertWarranty(eq(1L), eq(12), eq(NOW), eq(NOW.plus(Duration.ofDays(360L))),
                eq("ACTIVE"), eq(NOW))).thenReturn(10L);

        AdminWarrantyRow row = service.adminRegisterSerial(7L, " SN-NEW ", null, "a@example.com", 100L);

        assertEquals(10L, row.warrantyId());
        assertEquals("SN-NEW", row.serialNumber());
        assertEquals(12, row.warrantyMonths());
        assertEquals("ACTIVE", row.status());
        assertEquals(11L, row.customerId());
        assertTrue(row.repairTimeline().isEmpty());
    }

    @Test
    void adminRegisterSerialRejectsDuplicateSerial() {
        when(repository.existsBySerialNumber("SN-NEW")).thenReturn(true);

        assertThrows(IllegalStateException.class,
                () -> service.adminRegisterSerial(7L, "SN-NEW", 12, null, null));
        verify(repository, never()).insertSerial(any(), any(), any(), any(), any(), any());
    }

    @Test
    void adminUpdateClaimStatusToResolvedMovesWarrantyReadyForPickup() {
        when(repository.findClaimById(50L)).thenReturn(Optional.of(new WarrantyClaim(
                50L, 10L, "RMA-2026-0001", "Lỗi nguồn", "REPAIRING", NOW.minus(Duration.ofDays(1)), null)));
        when(repository.findWarrantyById(10L)).thenReturn(Optional.of(warranty(
                10L, 1L, NOW.minus(Duration.ofDays(30)), NOW.plus(Duration.ofDays(300)), "IN_REPAIR")));
        when(repository.findSerialById(1L)).thenReturn(Optional.of(serial(1L, 11L)));
        when(repository.findEventsByClaimIds(List.of(50L))).thenReturn(List.of());

        AdminWarrantyRow row = service.adminUpdateClaimStatus(50L, "resolved");

        assertEquals("RESOLVED", row.claimStatus());
        assertEquals(NOW, row.resolvedAt());
        assertEquals("READY_FOR_PICKUP", row.status());
        verify(repository).updateClaimStatus(50L, "RESOLVED", NOW);
        verify(repository).updateWarrantyStatus(10L, "READY_FOR_PICKUP", NOW);
    }

    @Test
    void adminUpdateClaimStatusRejectsUnknownStatus() {
        assertThrows(IllegalArgumentException.class,
                () -> service.adminUpdateClaimStatus(50L, "DONE"));
    }

    @Test
    void adminAddRepairEventAppendsNextStep() {
        when(repository.findClaimById(50L)).thenReturn(Optional.of(new WarrantyClaim(
                50L, 10L, "RMA-2026-0001", "Lỗi nguồn", "REPAIRING", NOW.minus(Duration.ofDays(1)), null)));
        when(repository.maxStepOrder(50L)).thenReturn(1);
        when(repository.findWarrantyById(10L)).thenReturn(Optional.of(warranty(
                10L, 1L, NOW.minus(Duration.ofDays(30)), NOW.plus(Duration.ofDays(300)), "IN_REPAIR")));
        when(repository.findSerialById(1L)).thenReturn(Optional.of(serial(1L, 11L)));
        when(repository.findEventsByClaimIds(List.of(50L))).thenReturn(List.of(
                new RepairEvent(1L, 50L, 1, "Tiếp nhận thiết bị", null, NOW, false),
                new RepairEvent(2L, 50L, 2, "Chẩn đoán", "Kiểm tra mainboard", NOW, true)));

        AdminWarrantyRow row = service.adminAddRepairEvent(50L, " Chẩn đoán ", "Kiểm tra mainboard", true);

        verify(repository).insertRepairEvent(50L, 2, "Chẩn đoán", "Kiểm tra mainboard", NOW, true);
        assertEquals(2, row.repairTimeline().size());
        assertEquals("Chẩn đoán", row.repairTimeline().get(1).title());
    }

    private SerialView serial(Long id, Long customerId) {
        return new SerialView(id, "SN-1", 7L, "Laptop 7", "Dell", "Laptop",
                customerId, "Nguyen Van A", "a@example.com", "0900000000", 100L, NOW.minus(Duration.ofDays(30)), NOW);
    }

    private Warranty warranty(Long id, Long serialId, Instant startsAt, Instant expiresAt, String status) {
        return new Warranty(id, serialId, 12, startsAt, expiresAt, status, startsAt, startsAt);
    }
}
