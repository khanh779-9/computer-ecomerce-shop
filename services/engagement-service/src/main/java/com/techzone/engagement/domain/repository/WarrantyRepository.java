package com.techzone.engagement.domain.repository;

import com.techzone.engagement.domain.model.RepairEvent;
import com.techzone.engagement.domain.model.SerialView;
import com.techzone.engagement.domain.model.Warranty;
import com.techzone.engagement.domain.model.WarrantyClaim;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WarrantyRepository {
    List<SerialView> searchSerials(String query);
    List<SerialView> findSerialsByCustomer(Long customerId);
    List<SerialView> findAllSerials();
    Optional<SerialView> findSerialByNumber(String serialNumber);
    Optional<SerialView> findSerialById(Long serialId);
    boolean existsBySerialNumber(String serialNumber);
    Long insertSerial(Long productId, String serialNumber, Long orderId, Long customerId,
                      Instant soldAt, Instant now);
    Optional<Warranty> findWarrantyById(Long warrantyId);
    Optional<Warranty> findWarrantyBySerialId(Long serialId);
    List<Warranty> findWarrantiesBySerialIds(Collection<Long> serialIds);
    Long insertWarranty(Long serialId, int months, Instant startsAt, Instant expiresAt,
                        String status, Instant now);
    void updateWarrantyStatus(Long warrantyId, String status, Instant now);
    List<WarrantyClaim> findClaimsByWarrantyIds(Collection<Long> warrantyIds);
    Optional<WarrantyClaim> findClaimById(Long claimId);
    boolean existsByRmaCode(String rmaCode);
    Long insertClaim(Long warrantyId, String rmaCode, String issue, String status, Instant receivedAt);
    void updateClaimStatus(Long claimId, String status, Instant resolvedAt);
    int maxStepOrder(Long claimId);
    Long insertRepairEvent(Long claimId, int stepOrder, String title, String description,
                           Instant eventAt, boolean completed);
    List<RepairEvent> findEventsByClaimIds(Collection<Long> claimIds);
}
