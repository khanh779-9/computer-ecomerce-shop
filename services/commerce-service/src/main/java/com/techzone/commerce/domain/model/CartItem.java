package com.techzone.commerce.domain.model;

public record CartItem(Long id, Long cartId, Long productId, Integer quantity) {
}
