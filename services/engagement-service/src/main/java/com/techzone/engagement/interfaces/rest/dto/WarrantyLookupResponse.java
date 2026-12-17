package com.techzone.engagement.interfaces.rest.dto;

import com.techzone.engagement.domain.model.WarrantyLookupItem;

import java.util.List;

public record WarrantyLookupResponse(
        String serialNumber,
        String customerName,
        String customerPhone,
        String productName,
        String productBrand,
        String productCategory,
        String purchaseDate,
        Integer warrantyPeriodMonths,
        String warrantyExpiryDate,
        String status,
        String rmaCode,
        String repairIssue,
        String claimStatus,
        List<RepairStepResponse> repairTimeline
) {
    public static WarrantyLookupResponse from(WarrantyLookupItem item) {
        return new WarrantyLookupResponse(
                item.serialNumber(), item.customerName(), item.customerPhone(), item.productName(),
                item.productBrand(), item.productCategory(), item.purchaseDate(),
                item.warrantyPeriodMonths(), item.warrantyExpiryDate(), item.status(),
                item.rmaCode(), item.repairIssue(), item.claimStatus(),
                RepairStepResponse.from(item.repairTimeline()));
    }
}
