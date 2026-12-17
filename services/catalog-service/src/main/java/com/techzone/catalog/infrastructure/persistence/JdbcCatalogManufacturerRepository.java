package com.techzone.catalog.infrastructure.persistence;

import com.techzone.catalog.domain.model.CatalogManufacturer;
import com.techzone.catalog.domain.repository.CatalogManufacturerRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class JdbcCatalogManufacturerRepository implements CatalogManufacturerRepository {

    private static final String STATS_SELECT = """
            SELECT m.id, m.name, m.slug, m.website, m.contact_email, m.phone, m.is_active,
                   COUNT(p.id) AS product_count
              FROM catalog.manufacturers m
              LEFT JOIN catalog.products p ON p.manufacturer_id = m.id
            """;

    private final JdbcTemplate jdbcTemplate;

    public JdbcCatalogManufacturerRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<CatalogManufacturer> findAllWithStats() {
        return jdbcTemplate.query(
                STATS_SELECT + " GROUP BY m.id, m.name, m.slug, m.website, m.contact_email, "
                        + "m.phone, m.is_active ORDER BY product_count DESC, m.name ASC",
                (rs, rowNum) -> map(rs));
    }

    @Override
    public List<String> findActiveNames() {
        return jdbcTemplate.queryForList(
                "SELECT name FROM catalog.manufacturers WHERE is_active = true ORDER BY name ASC",
                String.class);
    }

    @Override
    public Optional<CatalogManufacturer> findById(Long id) {
        List<CatalogManufacturer> rows = jdbcTemplate.query(
                STATS_SELECT + " WHERE m.id = ? GROUP BY m.id, m.name, m.slug, m.website, "
                        + "m.contact_email, m.phone, m.is_active",
                (rs, rowNum) -> map(rs),
                id);
        return rows.stream().findFirst();
    }

    @Override
    public boolean existsByNameIgnoreCase(String name) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM catalog.manufacturers WHERE LOWER(name) = LOWER(?))",
                Boolean.class,
                name);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public CatalogManufacturer create(
            String name,
            String slug,
            String website,
            String contactEmail,
            String phone,
            boolean active
    ) {
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO catalog.manufacturers (
                    name, slug, website, contact_email, phone, is_active, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, now(), now())
                RETURNING id
                """, Long.class, name, slug, website, contactEmail, phone, active);
        return new CatalogManufacturer(
                id, name, slug, website, contactEmail, phone, active, 0L);
    }

    @Override
    public CatalogManufacturer update(
            Long id,
            String name,
            String slug,
            String website,
            String contactEmail,
            String phone,
            boolean active
    ) {
        jdbcTemplate.update("""
                UPDATE catalog.manufacturers
                   SET name = ?, slug = ?, website = ?, contact_email = ?, phone = ?,
                       is_active = ?, updated_at = now()
                 WHERE id = ?
                """, name, slug, website, contactEmail, phone, active, id);
        return findById(id).orElse(new CatalogManufacturer(
                id, name, slug, website, contactEmail, phone, active, 0L));
    }

    @Override
    public void delete(Long id) {
        jdbcTemplate.update(
                "UPDATE catalog.products SET manufacturer_id = NULL WHERE manufacturer_id = ?", id);
        jdbcTemplate.update("DELETE FROM catalog.manufacturers WHERE id = ?", id);
    }

    private CatalogManufacturer map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new CatalogManufacturer(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("slug"),
                rs.getString("website"),
                rs.getString("contact_email"),
                rs.getString("phone"),
                rs.getBoolean("is_active"),
                rs.getLong("product_count"));
    }
}
