package com.techzone.commerce.domain.model;

import java.util.List;

public record CartView(Long id, List<CartLine> items, Integer totalItems, Long totalPrice) {
}
