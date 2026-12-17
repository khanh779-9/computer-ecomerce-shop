package com.techzone.catalog.domain.repository;

import com.techzone.catalog.domain.model.CatalogProduct;
import com.techzone.catalog.domain.model.CatalogProductDraft;

import java.util.List;
import java.util.Optional;

/** Persistence port owned by the domain/application layers. */
public interface CatalogProductRepository {

    List<CatalogProduct> findActive(String search, String category);

    Optional<CatalogProduct> findActiveById(Long id);

    /** Finds a product regardless of its active flag (administration use cases). */
    Optional<CatalogProduct> findById(Long id);

    List<String> findActiveCategories();

    List<CatalogProduct> findBestSellers(int limit);

    List<CatalogProduct> findLatest(int limit);

    Optional<CatalogProduct> updateReviewStats(Long productId, double rating, int reviewCount);

    CatalogProduct create(CatalogProductDraft draft);

    Optional<CatalogProduct> update(Long id, CatalogProductDraft draft);

    Optional<CatalogProduct> deactivate(Long id);
}
