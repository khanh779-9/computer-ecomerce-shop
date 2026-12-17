package com.techzone.engagement;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(properties = {
        "JWT_SECRET=ci-only-jwt-secret-with-at-least-32-characters",
        "JWT_ISSUER=techzone-computer"
})
class EngagementMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void engagementSchemaAndTablesExist() {
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('engagement.product_snapshots')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('engagement.customer_snapshots')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('engagement.product_serials')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('engagement.warranties')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('engagement.warranty_claims')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('engagement.warranty_repair_events')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('engagement.notifications')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('engagement.reviews')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('engagement.wishlists')::text", String.class));
    }

    @Test
    void engagementMigrationsAreAuditedSeparatelyFromMonolith() {
        Integer migrations = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                  FROM engagement.engagement_flyway_schema_history
                 WHERE success = true
                   AND version IN ('1', '2', '3', '4')
                """,
                Integer.class
        );
        assertNotNull(migrations);
        assertEquals(4, migrations);
    }
}
