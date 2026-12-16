package com.techzone.computer.modules.cart.service;

import com.techzone.computer.modules.cart.dto.CartDto;
import com.techzone.computer.modules.cart.dto.CartItemDto;
import com.techzone.computer.modules.cart.entity.Cart;
import com.techzone.computer.modules.cart.entity.CartItem;
import com.techzone.computer.modules.cart.repository.CartRepository;
import com.techzone.computer.modules.product.entity.Product;
import com.techzone.computer.modules.product.repository.ProductRepository;
import com.techzone.computer.modules.user.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class CartServiceImpl implements CartService {

    private final CartRepository cartRepository;
    private final ProductRepository productRepository;
    private final CustomerRepository customerRepository;

    @Override
    @Transactional
    public CartDto getCart(Long customerId, String guestId) {
        return toDto(getOrCreateCart(customerId, guestId));
    }

    @Override
    @Transactional
    public CartDto addItem(Long customerId, String guestId, Long productId, Integer quantity) {
        Cart cart = getOrCreateCart(customerId, guestId);
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm có ID: " + productId));

        int availableStock = product.getStock() != null ? product.getStock() : 0;
        if (availableStock <= 0) {
            throw new IllegalArgumentException("Sản phẩm hiện đang tạm hết hàng");
        }

        int qtyToAdd = quantity != null && quantity > 0 ? quantity : 1;
        Optional<CartItem> existingItem = findItem(cart, productId);

        if (existingItem.isPresent()) {
            CartItem item = existingItem.get();
            int currentQuantity = item.getQuantity() != null ? item.getQuantity() : 0;
            int newQuantity = Math.min(currentQuantity + qtyToAdd, availableStock);
            if (newQuantity <= 0) {
                throw new IllegalArgumentException("Sản phẩm hiện đang tạm hết hàng");
            }
            item.setQuantity(newQuantity);
        } else {
            CartItem newItem = CartItem.builder()
                    .cart(cart)
                    .productId(productId)
                    .quantity(Math.min(qtyToAdd, availableStock))
                    .build();
            cart.getItems().add(newItem);
        }

        return toDto(cartRepository.save(cart));
    }

    @Override
    @Transactional
    public CartDto updateItemQuantity(Long customerId, String guestId, Long productId, Integer quantity) {
        Cart cart = getOrCreateCart(customerId, guestId);
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm"));

        if (quantity == null || quantity <= 0) {
            cart.getItems().removeIf(item -> productId.equals(item.getProductId()));
        } else {
            findItem(cart, productId).ifPresent(item -> {
                int availableStock = product.getStock() != null ? product.getStock() : 0;
                if (availableStock <= 0) {
                    throw new IllegalArgumentException("Sản phẩm hiện đang tạm hết hàng");
                }
                item.setQuantity(Math.min(quantity, availableStock));
            });
        }

        return toDto(cartRepository.save(cart));
    }

    @Override
    @Transactional
    public CartDto removeItem(Long customerId, String guestId, Long productId) {
        Cart cart = getOrCreateCart(customerId, guestId);
        cart.getItems().removeIf(item -> productId.equals(item.getProductId()));
        return toDto(cartRepository.save(cart));
    }

    @Override
    @Transactional
    public void clearCart(Long customerId, String guestId) {
        Cart cart = getOrCreateCart(customerId, guestId);
        cart.getItems().clear();
        cartRepository.save(cart);
    }

    /**
     * Resolve the owner exclusively from a trusted server-side identity. Guest
     * identifiers are opaque values issued in an HttpOnly cookie; callers can
     * never choose another customer's id through a query parameter.
     */
    private Cart getOrCreateCart(Long customerId, String guestId) {
        if (customerId != null) {
            if (!customerRepository.existsById(customerId)) {
                throw new IllegalArgumentException("Không tìm thấy tài khoản khách hàng");
            }

            Cart customerCart = cartRepository.findByCustomerIdWithItems(customerId).orElse(null);
            if (guestId != null && !guestId.isBlank()) {
                Cart guestCart = cartRepository.findBySessionIdWithItems(guestId).orElse(null);
                if (guestCart != null && !java.util.Objects.equals(
                        guestCart.getId(), customerCart == null ? null : customerCart.getId())) {
                    if (customerCart == null) {
                        // Convert the guest cart into the authenticated customer's cart.
                        guestCart.setCustomerId(customerId);
                        guestCart.setSessionId(null);
                        return cartRepository.save(guestCart);
                    }
                    mergeGuestCart(customerCart, guestCart);
                    cartRepository.delete(guestCart);
                }
            }
            if (customerCart != null) {
                return customerCart;
            }
            return cartRepository.save(Cart.builder().customerId(customerId).build());
        }

        if (guestId == null || guestId.isBlank()) {
            throw new IllegalArgumentException("Thiếu định danh giỏ hàng khách");
        }
        return cartRepository.findBySessionIdWithItems(guestId)
                .orElseGet(() -> cartRepository.save(Cart.builder().sessionId(guestId).build()));
    }

    private void mergeGuestCart(Cart customerCart, Cart guestCart) {
        for (CartItem guestItem : guestCart.getItems()) {
            Product product = productRepository.findById(guestItem.getProductId()).orElse(null);
            if (product == null) {
                continue;
            }
            int availableStock = product.getStock() != null ? product.getStock() : 0;
            if (availableStock <= 0) {
                continue;
            }
            int guestQuantity = guestItem.getQuantity() != null ? guestItem.getQuantity() : 0;
            Optional<CartItem> existing = findItem(customerCart, guestItem.getProductId());
            if (existing.isPresent()) {
                int combined = (existing.get().getQuantity() != null ? existing.get().getQuantity() : 0) + guestQuantity;
                existing.get().setQuantity(Math.min(combined, availableStock));
            } else {
                CartItem item = CartItem.builder()
                        .cart(customerCart)
                        .productId(guestItem.getProductId())
                        .quantity(Math.min(guestQuantity, availableStock))
                        .build();
                customerCart.getItems().add(item);
            }
        }
        cartRepository.save(customerCart);
    }

    private Optional<CartItem> findItem(Cart cart, Long productId) {
        return cart.getItems().stream()
                .filter(item -> productId.equals(item.getProductId()))
                .findFirst();
    }

    private CartDto toDto(Cart cart) {
        List<Long> productIds = cart.getItems().stream()
                .map(CartItem::getProductId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, Product> products = new HashMap<>();
        productRepository.findAllById(productIds)
                .forEach(product -> products.put(product.getId(), product));

        List<CartItemDto> items = new ArrayList<>();
        int totalItems = 0;
        long totalPrice = 0L;

        for (CartItem item : cart.getItems()) {
            Product product = products.get(item.getProductId());
            if (product == null) {
                continue;
            }

            int quantity = item.getQuantity() != null ? item.getQuantity() : 0;
            long price = product.getPrice() != null ? product.getPrice() : 0L;
            long itemSubtotal = price * quantity;

            totalItems += quantity;
            totalPrice += itemSubtotal;

            items.add(CartItemDto.builder()
                    .id(item.getId())
                    .productId(product.getId())
                    .sku(product.getSku())
                    .name(product.getName())
                    .brand(product.getBrand())
                    .category(product.getCategory())
                    .price(price)
                    .oldPrice(product.getOldPrice())
                    .art(product.getArt())
                    .tint(product.getTint())
                    .stock(product.getStock())
                    .quantity(quantity)
                    .subtotal(itemSubtotal)
                    .build());
        }

        return CartDto.builder()
                .id(cart.getId())
                .items(items)
                .totalItems(totalItems)
                .totalPrice(totalPrice)
                .build();
    }
}
