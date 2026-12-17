package com.techzone.orders.domain.model;

public record CancellationResult(Order order, boolean cancelledNow) {
}
