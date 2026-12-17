package com.techzone.engagement.interfaces.rest.dto;

import com.techzone.engagement.domain.model.AdminWarrantyRow;

import java.time.Instant;
import java.util.List;

public record AdminWarrantyRowResponse(
        Long warrantyId,
        Long serialId,
        String serialNumber,
        Long productId,
        String productName,
        String productBrand,
        Long customerId,
        String customerName,
        String customerEmail,
        String customerPhone,
        Instant startsAt,
        Instant expiresAt,
        Integer warrantyMonths,
        String status,
        Long claimId,
        String rmaCode,
        String claimIssue,
        String claimStatus,
        Instant receivedAt,
        Instant resolvedAt,
        List<RepairStepResponse> repairTimeline
) {
    public static AdminWarrantyRowResponse from(AdminWarrantyRow row) {
        return new AdminWarrantyRowResponse(
                row.warrantyId(), row.serialId(), row.serialNumber(), row.productId(),
                row.productName(), row.productBrand(), row.customerId(), row.customerName(),
                row.customerEmail(), row.customerPhone(), row.startsAt(), row.expiresAt(),
                row.warrantyMonths(), row.status(), row.claimId(), row.rmaCode(), row.claimIssue(),
                row.claimStatus(), row.receivedAt(), row.resolvedAt(),
                RepairStepResponse.from(row.repairTimeline()));
    }
}
