package com.techzone.computer.modules.cart.service;

import com.techzone.computer.modules.cart.dto.CartDto;

public interface CartService {
    CartDto getCart(Long customerId, String guestId);
    CartDto addItem(Long customerId, String guestId, Long productId, Integer quantity);
    CartDto updateItemQuantity(Long customerId, String guestId, Long productId, Integer quantity);
    CartDto removeItem(Long customerId, String guestId, Long productId);
    void clearCart(Long customerId, String guestId);
}
