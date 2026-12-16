package com.techzone.catalog.domain.repository;

import com.techzone.catalog.domain.model.CatalogProduct;

import java.util.List;
import java.util.Optional;

/** Persistence port owned by the domain/application layers. */
public interface CatalogProductRepository {

    List<CatalogProduct> findActive(String search, String category);

    Optional<CatalogProduct> findActiveById(Long id);

    List<String> findActiveCategories();

    List<CatalogProduct> findBestSellers(int limit);

    List<CatalogProduct> findLatest(int limit);
}
