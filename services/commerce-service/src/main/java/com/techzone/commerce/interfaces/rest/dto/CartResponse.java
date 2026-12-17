package com.techzone.commerce.interfaces.rest.dto;

import com.techzone.commerce.domain.model.CartView;

import java.util.List;

public record CartResponse(
        Long id,
        List<CartItemResponse> items,
        Integer totalItems,
        Long totalPrice
) {
    public static CartResponse from(CartView view) {
        return new CartResponse(
                view.id(),
                view.items().stream().map(CartItemResponse::from).toList(),
                view.totalItems(),
                view.totalPrice());
    }
}
