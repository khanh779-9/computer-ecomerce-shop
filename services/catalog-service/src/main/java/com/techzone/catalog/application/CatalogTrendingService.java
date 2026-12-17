package com.techzone.catalog.application;

import com.techzone.catalog.domain.repository.CatalogTrendingRepository;

import java.util.List;

/** Trending search keywords with deterministic defaults when no data exists. */
public final class CatalogTrendingService {

    private static final List<String> DEFAULTS = List.of(
            "Laptop Gaming",
            "RTX 4060",
            "Bàn phím cơ",
            "Màn hình 2K",
            "Logitech G304",
            "Tai nghe chụp tai",
            "Core i7 14700K",
            "RAM 16GB"
    );

    private final CatalogTrendingRepository repository;

    public CatalogTrendingService(CatalogTrendingRepository repository) {
        this.repository = repository;
    }

    public void recordSearch(String query) {
        if (query == null) {
            return;
        }
        String term = query.trim().toLowerCase();
        if (term.length() < 2 || term.length() > 50) {
            return;
        }
        repository.incrementScore(term);
    }

    public List<String> getTrendingSearches() {
        List<String> top = repository.findTopTerms(8);
        return top == null || top.isEmpty() ? DEFAULTS : top;
    }
}
