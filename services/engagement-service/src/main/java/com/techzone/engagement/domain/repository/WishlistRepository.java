package com.techzone.engagement.domain.repository;

import com.techzone.engagement.domain.model.WishlistItem;

import java.time.Instant;
import java.util.List;

public interface WishlistRepository {
    List<WishlistItem> findByCustomer(Long customerId);
    WishlistItem add(Long customerId, Long productId, Instant now);
    void remove(Long customerId, Long productId);
    void clear(Long customerId);
}
