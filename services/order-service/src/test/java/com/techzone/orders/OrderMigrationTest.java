package com.techzone.orders;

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
class OrderMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void orderSchemaAndTablesExist() {
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('orders.orders')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('orders.order_items')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('orders.inventory_snapshots')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('orders.outbox_events')::text", String.class));
    }

    @Test
    void orderMigrationsAreAuditedSeparatelyFromMonolith() {
        Integer migrations = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                  FROM orders.orders_flyway_schema_history
                 WHERE success = true
                   AND version IN ('1', '2')
                """,
                Integer.class
        );
        assertNotNull(migrations);
        assertEquals(2, migrations);
    }
}
