package com.techzone.catalog;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class CatalogMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void catalogSchemaAndReadModelExist() {
        String table = jdbcTemplate.queryForObject(
                "SELECT to_regclass('catalog.products')::text",
                String.class
        );
        assertNotNull(table);

        Integer indexes = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                  FROM pg_indexes
                 WHERE schemaname = 'catalog'
                   AND indexname IN (
                       'idx_catalog_products_category',
                       'idx_catalog_products_brand',
                       'idx_catalog_products_name_lower',
                       'idx_catalog_products_active_sold',
                       'idx_catalog_products_active_created'
                   )
                """,
                Integer.class
        );
        assertNotNull(indexes);
        assertEquals(5, indexes);
    }

    @Test
    void catalogMigrationsAreAuditedSeparatelyFromMonolith() {
        Integer migrations = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                  FROM catalog.catalog_flyway_schema_history
                 WHERE success = true
                   AND version IN ('1', '2', '3')
                """,
                Integer.class
        );
        assertNotNull(migrations);
        assertEquals(3, migrations);
    }

    @Test
    void inboxConflictAndProjectionAuditTablesExist() {
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('catalog.inbox_events')::text",
                String.class
        ));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('catalog.event_conflicts')::text",
                String.class
        ));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('catalog.event_rejections')::text",
                String.class
        ));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('catalog.projection_events')::text",
                String.class
        ));
    }

    @Test
    void catalogReadModelRejectsInvalidFinancialAndInventoryValues() {
        Integer constraints = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                  FROM pg_constraint
                 WHERE connamespace = 'catalog'::regnamespace
                   AND conname IN (
                       'ck_catalog_products_price_nonnegative',
                       'ck_catalog_products_review_count_nonnegative',
                       'ck_catalog_products_sold_nonnegative',
                       'ck_catalog_products_stock_nonnegative',
                       'ck_catalog_products_warranty_nonnegative'
                   )
                """,
                Integer.class
        );
        assertNotNull(constraints);
        assertEquals(5, constraints);

        Boolean negativePriceRejected = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1
                      FROM pg_constraint
                     WHERE conname = 'ck_catalog_products_price_nonnegative'
                       AND contype = 'c'
                )
                """,
                Boolean.class
        );
        assertTrue(Boolean.TRUE.equals(negativePriceRejected));
    }
}
