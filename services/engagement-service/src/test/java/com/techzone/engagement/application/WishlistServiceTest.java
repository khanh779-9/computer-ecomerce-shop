package com.techzone.engagement.application;

import com.techzone.engagement.application.WishlistService.WishlistEntry;
import com.techzone.engagement.domain.model.ProductSnapshot;
import com.techzone.engagement.domain.model.WishlistItem;
import com.techzone.engagement.domain.port.TransactionRunner;
import com.techzone.engagement.domain.repository.SnapshotRepository;
import com.techzone.engagement.domain.repository.WishlistRepository;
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
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WishlistServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

    @Mock
    private WishlistRepository wishlists;
    @Mock
    private SnapshotRepository snapshots;

    private WishlistService service;

    private final TransactionRunner direct = new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };

    @BeforeEach
    void setUp() {
        service = new WishlistService(wishlists, snapshots, direct, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void addRejectsUnknownProduct() {
        when(snapshots.findProduct(7L)).thenReturn(Optional.empty());
        assertThrows(NoSuchElementException.class, () -> service.add(11L, 7L));
        verify(wishlists, never()).add(anyLong(), anyLong(), any());
    }

    @Test
    void addReturnsItemWithProductSnapshot() {
        ProductSnapshot product = product(7L);
        when(snapshots.findProduct(7L)).thenReturn(Optional.of(product));
        when(wishlists.add(11L, 7L, NOW)).thenReturn(new WishlistItem(1L, 7L, NOW));

        WishlistEntry entry = service.add(11L, 7L);

        assertEquals(1L, entry.item().id());
        assertEquals(product, entry.product());
    }

    @Test
    void listReturnsEmptyWithoutQueryingProducts() {
        when(wishlists.findByCustomer(11L)).thenReturn(List.of());
        assertEquals(List.of(), service.getMyWishlist(11L));
        verify(snapshots, never()).findProductsByIds(any());
    }

    @Test
    void listAttachesAvailableProductsAndToleratesMissingOnes() {
        when(wishlists.findByCustomer(11L)).thenReturn(List.of(
                new WishlistItem(1L, 7L, NOW), new WishlistItem(2L, 8L, NOW)));
        when(snapshots.findProductsByIds(List.of(7L, 8L))).thenReturn(Map.of(7L, product(7L)));

        List<WishlistEntry> entries = service.getMyWishlist(11L);

        assertEquals(2, entries.size());
        assertEquals(7L, entries.get(0).product().id());
        assertNull(entries.get(1).product());
    }

    @Test
    void removeAndClearRequireCustomerId() {
        assertThrows(IllegalArgumentException.class, () -> service.remove(null, 7L));
        assertThrows(IllegalArgumentException.class, () -> service.clear(null));
    }

    @Test
    void removeDelegatesToRepository() {
        service.remove(11L, 7L);
        verify(wishlists).remove(11L, 7L);
    }

    @Test
    void clearDelegatesToRepository() {
        service.clear(11L);
        verify(wishlists).clear(11L);
    }

    private ProductSnapshot product(Long id) {
        return new ProductSnapshot(id, "SKU-" + id, "Laptop " + id, "Dell", "Laptop", 1000L, null,
                5.0, 0, 0, 10, "laptop", null, null, "Mô tả", true);
    }
}
