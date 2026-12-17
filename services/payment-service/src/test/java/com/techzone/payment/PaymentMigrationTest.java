package com.techzone.payment;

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
class PaymentMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void paymentSchemaAndTablesExist() {
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('payment.payment_transactions')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('payment.payment_webhook_events')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('payment.payment_transaction_events')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('payment.payment_refund_requests')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('payment.outbox_events')::text", String.class));
    }

    @Test
    void paymentMigrationsAreAuditedSeparatelyFromMonolith() {
        Integer migrations = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                  FROM payment.payment_flyway_schema_history
                 WHERE success = true
                   AND version IN ('1', '2')
                """,
                Integer.class
        );
        assertNotNull(migrations);
        assertEquals(2, migrations);
    }
}
