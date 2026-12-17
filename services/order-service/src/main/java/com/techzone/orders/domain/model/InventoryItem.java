package com.techzone.orders.domain.model;

public record InventoryItem(Long productId, String name, Long price, Integer stock, boolean active) {
}
