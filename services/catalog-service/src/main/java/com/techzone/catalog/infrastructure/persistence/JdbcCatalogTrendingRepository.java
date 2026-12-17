package com.techzone.catalog.infrastructure.persistence;

import com.techzone.catalog.domain.repository.CatalogTrendingRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class JdbcCatalogTrendingRepository implements CatalogTrendingRepository {

    private final JdbcTemplate jdbcTemplate;

    public JdbcCatalogTrendingRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void incrementScore(String term) {
        jdbcTemplate.update("""
                INSERT INTO catalog.trending_searches (term, score, updated_at)
                VALUES (?, 1, now())
                ON CONFLICT (term) DO UPDATE
                   SET score = catalog.trending_searches.score + 1,
                       updated_at = now()
                """, term);
    }

    @Override
    public List<String> findTopTerms(int limit) {
        return jdbcTemplate.queryForList("""
                SELECT term
                  FROM catalog.trending_searches
                 ORDER BY score DESC, updated_at DESC, term ASC
                 LIMIT ?
                """, String.class, limit);
    }
}
