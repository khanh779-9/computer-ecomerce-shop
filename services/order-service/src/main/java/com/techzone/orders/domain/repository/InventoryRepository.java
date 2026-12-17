package com.techzone.orders.domain.repository;

import com.techzone.orders.domain.model.CatalogProductSnapshot;
import com.techzone.orders.domain.model.InventoryItem;

public interface InventoryRepository {
    InventoryItem deductStock(Long productId, int quantity);
    void restoreStock(Long productId, int quantity);
    void upsertSnapshot(CatalogProductSnapshot snapshot);
    void markInactive(Long productId);
}
