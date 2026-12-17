package com.techzone.catalog.domain.repository;

import java.util.List;

public interface CatalogTrendingRepository {

    void incrementScore(String term);

    List<String> findTopTerms(int limit);
}
