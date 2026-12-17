package com.techzone.commerce.domain.repository;

import com.techzone.commerce.domain.model.Cart;
import com.techzone.commerce.domain.model.CartItem;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CartRepository {
    Optional<Cart> findCustomerCart(Long customerId);
    Optional<Cart> findGuestCart(String sessionId);
    Cart createCustomerCart(Long customerId, Instant now);
    Cart createGuestCart(String sessionId, Instant now);
    Optional<Cart> findById(Long cartId);
    List<CartItem> findItems(Long cartId);
    Optional<CartItem> findItem(Long cartId, Long productId);
    void addOrUpdateItem(Long cartId, Long productId, int quantity, Instant now);
    void updateItemQuantity(Long cartId, Long productId, int quantity, Instant now);
    void deleteItem(Long cartId, Long productId, Instant now);
    void clearItems(Long cartId, Instant now);
    void deleteCart(Long cartId);
    void convertGuestCart(Long cartId, Long customerId, Instant now);
    void mergeGuestIntoCustomer(Long customerCartId, Long guestCartId, Instant now);
    void touch(Long cartId, Instant now);
}
