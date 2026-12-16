package com.techzone.catalog.application;

import com.techzone.catalog.domain.exception.ProductNotFoundException;
import com.techzone.catalog.domain.model.CatalogProduct;
import com.techzone.catalog.domain.repository.CatalogProductRepository;

import java.util.List;
import java.util.Locale;

/**
 * Application use cases for public catalog reads. This class intentionally has
 * no Spring or persistence annotations.
 */
public final class CatalogQueryService {

    private static final int COLLECTION_LIMIT = 10;
    private static final String ALL_CATEGORIES = "Tất cả";

    private final CatalogProductRepository repository;

    public CatalogQueryService(CatalogProductRepository repository) {
        this.repository = repository;
    }

    public List<CatalogProduct> findProducts(String search, String category) {
        return repository.findActive(normalizeSearch(search), normalizeCategory(category));
    }

    public CatalogProduct getProduct(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("Thiếu productId");
        }
        return repository.findActiveById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
    }

    public List<String> findCategories() {
        return repository.findActiveCategories();
    }

    public List<CatalogProduct> findBestSellers() {
        return repository.findBestSellers(COLLECTION_LIMIT);
    }

    public List<CatalogProduct> findLatest() {
        return repository.findLatest(COLLECTION_LIMIT);
    }

    private String normalizeSearch(String search) {
        if (search == null || search.isBlank()) {
            return null;
        }
        return search.trim();
    }

    private String normalizeCategory(String category) {
        if (category == null || category.isBlank()) {
            return null;
        }
        String normalized = category.trim();
        return normalized.toLowerCase(Locale.ROOT).equals(ALL_CATEGORIES.toLowerCase(Locale.ROOT))
                ? null
                : normalized;
    }
}
