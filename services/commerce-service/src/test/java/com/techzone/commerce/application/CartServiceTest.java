package com.techzone.commerce.application;

import com.techzone.commerce.domain.model.Cart;
import com.techzone.commerce.domain.model.CartItem;
import com.techzone.commerce.domain.model.CartProduct;
import com.techzone.commerce.domain.model.CartView;
import com.techzone.commerce.domain.port.TransactionRunner;
import com.techzone.commerce.domain.repository.CartRepository;
import com.techzone.commerce.domain.repository.ProductSnapshotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

    @Mock
    private CartRepository carts;
    @Mock
    private ProductSnapshotRepository products;

    private CartService service;

    private final TransactionRunner directTransactions = new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };

    @BeforeEach
    void setUp() {
        service = new CartService(carts, products, directTransactions,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void addItemCapsQuantityAtAvailableStock() {
        Cart guestCart = new Cart(1L, null, "guest-session");
        CartProduct product = product(7L, 3, true);
        when(carts.findGuestCart("guest-session")).thenReturn(Optional.of(guestCart));
        when(products.findById(7L)).thenReturn(Optional.of(product));
        when(carts.findItem(1L, 7L)).thenReturn(Optional.of(new CartItem(5L, 1L, 7L, 2)));
        when(carts.findItems(1L)).thenReturn(List.of(new CartItem(5L, 1L, 7L, 3)));
        when(products.findAllById(any())).thenReturn(Map.of(7L, product));

        CartView view = service.addItem(null, "guest-session", 7L, 5);

        verify(carts).addOrUpdateItem(1L, 7L, 3, NOW);
        assertEquals(3, view.totalItems());
        assertEquals(3000L, view.totalPrice());
        assertEquals(1, view.items().size());
    }

    @Test
    void addItemRejectsInactiveProduct() {
        when(carts.findGuestCart("guest-session"))
                .thenReturn(Optional.of(new Cart(1L, null, "guest-session")));
        when(products.findById(7L)).thenReturn(Optional.of(product(7L, 3, false)));

        assertThrows(IllegalArgumentException.class,
                () -> service.addItem(null, "guest-session", 7L, 1));
        verify(carts, never()).addOrUpdateItem(any(), any(), any(Integer.class), any());
    }

    @Test
    void addItemRejectsOutOfStockProduct() {
        when(carts.findGuestCart("guest-session"))
                .thenReturn(Optional.of(new Cart(1L, null, "guest-session")));
        when(products.findById(7L)).thenReturn(Optional.of(product(7L, 0, true)));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.addItem(null, "guest-session", 7L, 1));
        assertEquals("Sản phẩm hiện đang tạm hết hàng", error.getMessage());
    }

    @Test
    void guestCartIsConvertedWhenCustomerLogsIn() {
        when(carts.findCustomerCart(11L)).thenReturn(Optional.empty());
        when(carts.findGuestCart("guest-session"))
                .thenReturn(Optional.of(new Cart(1L, null, "guest-session")));
        when(carts.findById(1L)).thenReturn(Optional.of(new Cart(1L, 11L, null)));
        when(carts.findItems(1L)).thenReturn(List.of(new CartItem(5L, 1L, 7L, 1)));
        when(products.findAllById(any())).thenReturn(Map.of(7L, product(7L, 3, true)));

        CartView view = service.getCart(11L, "guest-session");

        verify(carts).convertGuestCart(1L, 11L, NOW);
        verify(carts, never()).mergeGuestIntoCustomer(any(), any(), any());
        assertEquals(1, view.totalItems());
    }

    private CartProduct product(Long id, int stock, boolean active) {
        return new CartProduct(id, "SKU-" + id, "Laptop " + id, "Dell", "Laptop",
                1000L, 1200L, "laptop", "blue", stock, active);
    }
}
