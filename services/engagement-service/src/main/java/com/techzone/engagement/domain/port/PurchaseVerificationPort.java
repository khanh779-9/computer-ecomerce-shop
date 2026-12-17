package com.techzone.engagement.domain.port;

/** Checks Order service for a verified purchase without touching its database. */
public interface PurchaseVerificationPort {
    boolean hasPurchased(Long customerId, Long productId, Long orderId);

    boolean orderContainsProduct(Long orderId, Long productId);
}
