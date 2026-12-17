package com.techzone.commerce.application;

import com.techzone.commerce.domain.model.Cart;
import com.techzone.commerce.domain.model.CartItem;
import com.techzone.commerce.domain.model.CartLine;
import com.techzone.commerce.domain.model.CartProduct;
import com.techzone.commerce.domain.model.CartView;
import com.techzone.commerce.domain.port.TransactionRunner;
import com.techzone.commerce.domain.repository.CartRepository;
import com.techzone.commerce.domain.repository.ProductSnapshotRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public class CartService {

    private final CartRepository cartRepository;
    private final ProductSnapshotRepository productRepository;
    private final TransactionRunner transactions;
    private final Clock clock;

    public CartService(
            CartRepository cartRepository,
            ProductSnapshotRepository productRepository,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.cartRepository = cartRepository;
        this.productRepository = productRepository;
        this.transactions = transactions;
        this.clock = clock;
    }

    public CartView getCart(Long customerId, String guestId) {
        return transactions.inTransaction(() -> toView(getOrCreateCart(customerId, guestId)));
    }

    public CartView addItem(Long customerId, String guestId, Long productId, Integer quantity) {
        return transactions.inTransaction(() -> {
            Cart cart = getOrCreateCart(customerId, guestId);
            CartProduct product = productRepository.findById(productId)
                    .filter(CartProduct::active)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Không tìm thấy sản phẩm có ID: " + productId));

            int availableStock = product.stock() != null ? product.stock() : 0;
            if (availableStock <= 0) {
                throw new IllegalArgumentException("Sản phẩm hiện đang tạm hết hàng");
            }

            int qtyToAdd = quantity != null && quantity > 0 ? quantity : 1;
            Optional<CartItem> existingItem = cartRepository.findItem(cart.id(), productId);
            int newQuantity;
            if (existingItem.isPresent()) {
                int current = existingItem.get().quantity() != null ? existingItem.get().quantity() : 0;
                newQuantity = Math.min(current + qtyToAdd, availableStock);
            } else {
                newQuantity = Math.min(qtyToAdd, availableStock);
            }
            if (newQuantity <= 0) {
                throw new IllegalArgumentException("Sản phẩm hiện đang tạm hết hàng");
            }
            cartRepository.addOrUpdateItem(cart.id(), productId, newQuantity, now());
            return toView(cart);
        });
    }

    public CartView updateItemQuantity(Long customerId, String guestId, Long productId, Integer quantity) {
        return transactions.inTransaction(() -> {
            Cart cart = getOrCreateCart(customerId, guestId);
            CartProduct product = productRepository.findById(productId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm"));

            if (quantity == null || quantity <= 0) {
                cartRepository.deleteItem(cart.id(), productId, now());
            } else if (cartRepository.findItem(cart.id(), productId).isPresent()) {
                int availableStock = product.stock() != null ? product.stock() : 0;
                if (availableStock <= 0) {
                    throw new IllegalArgumentException("Sản phẩm hiện đang tạm hết hàng");
                }
                cartRepository.updateItemQuantity(
                        cart.id(), productId, Math.min(quantity, availableStock), now());
            } else {
                cartRepository.touch(cart.id(), now());
            }
            return toView(cart);
        });
    }

    public CartView removeItem(Long customerId, String guestId, Long productId) {
        return transactions.inTransaction(() -> {
            Cart cart = getOrCreateCart(customerId, guestId);
            cartRepository.deleteItem(cart.id(), productId, now());
            return toView(cart);
        });
    }

    public void clearCart(Long customerId, String guestId) {
        transactions.inTransaction(() -> {
            Cart cart = getOrCreateCart(customerId, guestId);
            cartRepository.clearItems(cart.id(), now());
            return null;
        });
    }

    /**
     * Resolve the owner exclusively from a trusted server-side identity. Guest
     * identifiers are opaque values issued in an HttpOnly cookie.
     */
    private Cart getOrCreateCart(Long customerId, String guestId) {
        if (customerId != null) {
            Cart customerCart = cartRepository.findCustomerCart(customerId).orElse(null);
            if (guestId != null && !guestId.isBlank()) {
                Cart guestCart = cartRepository.findGuestCart(guestId).orElse(null);
                if (guestCart != null && !Objects.equals(
                        guestCart.id(), customerCart == null ? null : customerCart.id())) {
                    if (customerCart == null) {
                        cartRepository.convertGuestCart(guestCart.id(), customerId, now());
                        return cartRepository.findById(guestCart.id())
                                .orElseThrow(() -> new IllegalStateException("Không thể chuyển giỏ hàng"));
                    }
                    cartRepository.mergeGuestIntoCustomer(customerCart.id(), guestCart.id(), now());
                    customerCart = cartRepository.findCustomerCart(customerId).orElse(customerCart);
                }
            }
            if (customerCart != null) {
                return customerCart;
            }
            return cartRepository.createCustomerCart(customerId, now());
        }

        if (guestId == null || guestId.isBlank()) {
            throw new IllegalArgumentException("Thiếu định danh giỏ hàng khách");
        }
        return cartRepository.findGuestCart(guestId)
                .orElseGet(() -> cartRepository.createGuestCart(guestId, now()));
    }

    private CartView toView(Cart cart) {
        List<CartItem> cartItems = cartRepository.findItems(cart.id());
        List<Long> productIds = cartItems.stream()
                .map(CartItem::productId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, CartProduct> products = productRepository.findAllById(productIds);

        List<CartLine> lines = new ArrayList<>();
        int totalItems = 0;
        long totalPrice = 0L;

        for (CartItem item : cartItems) {
            CartProduct product = products.get(item.productId());
            if (product == null || !product.active()) {
                continue;
            }
            int quantity = item.quantity() != null ? item.quantity() : 0;
            long price = product.price() != null ? product.price() : 0L;
            long itemSubtotal = price * quantity;

            totalItems += quantity;
            totalPrice += itemSubtotal;

            lines.add(new CartLine(
                    item.id(),
                    product.id(),
                    product.sku(),
                    product.name(),
                    product.brand(),
                    product.category(),
                    price,
                    product.oldPrice(),
                    product.art(),
                    product.tint(),
                    product.stock(),
                    quantity,
                    itemSubtotal
            ));
        }

        return new CartView(cart.id(), lines, totalItems, totalPrice);
    }

    private Instant now() {
        return clock.instant();
    }
}
