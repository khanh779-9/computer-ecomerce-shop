package com.techzone.engagement.domain.model;

import java.time.Instant;

public record WishlistItem(Long id, Long productId, Instant createdAt) {
}
