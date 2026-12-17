package com.techzone.catalog.infrastructure.persistence;

import com.techzone.catalog.domain.model.CatalogBrand;
import com.techzone.catalog.domain.repository.CatalogBrandRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class JdbcCatalogBrandRepository implements CatalogBrandRepository {

    private static final String STATS_SELECT = """
            SELECT b.id, b.name, b.slug, b.is_active,
                   COUNT(p.id) AS product_count,
                   COALESCE(SUM(p.stock), 0) AS total_stock,
                   COALESCE(SUM(p.sold), 0) AS total_sold
              FROM catalog.brands b
              LEFT JOIN catalog.products p ON p.brand_id = b.id
            """;

    private final JdbcTemplate jdbcTemplate;

    public JdbcCatalogBrandRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<CatalogBrand> findAllWithStats() {
        return jdbcTemplate.query(
                STATS_SELECT + " GROUP BY b.id, b.name, b.slug, b.is_active "
                        + " ORDER BY product_count DESC, b.name ASC",
                (rs, rowNum) -> map(rs));
    }

    @Override
    public List<String> findAllNames() {
        return jdbcTemplate.queryForList(
                "SELECT name FROM catalog.brands ORDER BY name ASC", String.class);
    }

    @Override
    public Optional<CatalogBrand> findById(Long id) {
        List<CatalogBrand> rows = jdbcTemplate.query(
                STATS_SELECT + " WHERE b.id = ? GROUP BY b.id, b.name, b.slug, b.is_active",
                (rs, rowNum) -> map(rs),
                id);
        return rows.stream().findFirst();
    }

    @Override
    public boolean existsByNameIgnoreCase(String name) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM catalog.brands WHERE LOWER(name) = LOWER(?))",
                Boolean.class,
                name);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public CatalogBrand create(String name, String slug, boolean active) {
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO catalog.brands (name, slug, is_active, created_at, updated_at)
                VALUES (?, ?, ?, now(), now())
                RETURNING id
                """, Long.class, name, slug, active);
        return new CatalogBrand(id, name, slug, active, 0L, 0L, 0L);
    }

    @Override
    public CatalogBrand update(Long id, String name, String slug, boolean active) {
        jdbcTemplate.update("""
                UPDATE catalog.brands
                   SET name = ?, slug = ?, is_active = ?, updated_at = now()
                 WHERE id = ?
                """, name, slug, active, id);
        return findById(id).orElse(new CatalogBrand(id, name, slug, active, 0L, 0L, 0L));
    }

    @Override
    public void delete(Long id) {
        jdbcTemplate.update("UPDATE catalog.products SET brand_id = NULL WHERE brand_id = ?", id);
        jdbcTemplate.update("DELETE FROM catalog.brands WHERE id = ?", id);
    }

    private CatalogBrand map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new CatalogBrand(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("slug"),
                rs.getBoolean("is_active"),
                rs.getLong("product_count"),
                rs.getLong("total_stock"),
                rs.getLong("total_sold"));
    }
}
