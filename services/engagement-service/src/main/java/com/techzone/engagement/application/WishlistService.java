package com.techzone.engagement.application;

import com.techzone.engagement.domain.model.ProductSnapshot;
import com.techzone.engagement.domain.model.WishlistItem;
import com.techzone.engagement.domain.port.TransactionRunner;
import com.techzone.engagement.domain.repository.SnapshotRepository;
import com.techzone.engagement.domain.repository.WishlistRepository;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

public class WishlistService {

    private final WishlistRepository wishlists;
    private final SnapshotRepository snapshots;
    private final TransactionRunner transactions;
    private final Clock clock;

    public WishlistService(
            WishlistRepository wishlists,
            SnapshotRepository snapshots,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.wishlists = wishlists;
        this.snapshots = snapshots;
        this.transactions = transactions;
        this.clock = clock;
    }

    public List<WishlistEntry> getMyWishlist(Long customerId) {
        requireCustomer(customerId);
        List<WishlistItem> rows = wishlists.findByCustomer(customerId);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, ProductSnapshot> products = snapshots.findProductsByIds(
                rows.stream().map(WishlistItem::productId).toList());
        return rows.stream()
                .map(row -> new WishlistEntry(row, products.get(row.productId())))
                .toList();
    }

    public WishlistEntry add(Long customerId, Long productId) {
        requireCustomer(customerId);
        return transactions.inTransaction(() -> {
            ProductSnapshot product = snapshots.findProduct(productId)
                    .orElseThrow(() -> new NoSuchElementException(
                            "Không tìm thấy sản phẩm #" + productId));
            WishlistItem item = wishlists.add(customerId, productId, clock.instant());
            return new WishlistEntry(item, product);
        });
    }

    public void remove(Long customerId, Long productId) {
        requireCustomer(customerId);
        transactions.inTransaction(() -> {
            wishlists.remove(customerId, productId);
            return null;
        });
    }

    public void clear(Long customerId) {
        requireCustomer(customerId);
        transactions.inTransaction(() -> {
            wishlists.clear(customerId);
            return null;
        });
    }

    private void requireCustomer(Long customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("Thiếu định danh khách hàng");
        }
    }

    public record WishlistEntry(WishlistItem item, ProductSnapshot product) {
    }
}
