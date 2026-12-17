package com.techzone.engagement.domain.model;

import java.time.Instant;

public record SerialView(
        Long id,
        String serialNumber,
        Long productId,
        String productName,
        String productBrand,
        String productCategory,
        Long customerId,
        String customerName,
        String customerEmail,
        String customerPhone,
        Long orderId,
        Instant soldAt,
        Instant createdAt
) {
}
