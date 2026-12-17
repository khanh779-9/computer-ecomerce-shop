package com.techzone.commerce.domain.repository;

import com.techzone.commerce.domain.model.CartProduct;
import com.techzone.commerce.domain.model.CatalogProductSnapshot;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

public interface ProductSnapshotRepository {
    Optional<CartProduct> findById(Long productId);
    Map<Long, CartProduct> findAllById(Collection<Long> productIds);
    Optional<CatalogProductSnapshot> findRaw(Long productId);
    void upsert(CatalogProductSnapshot snapshot);
}
