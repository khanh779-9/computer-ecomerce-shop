package com.techzone.computer;

import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import com.techzone.computer.modules.outbox.service.OutboxService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies that Flyway owns the schema history. The test intentionally does
 * not execute seed SQL manually; Flyway is the only migration authority.
 */
@SpringBootTest(properties = {
        "techzone.messaging.outbox.enabled=false",
        "JWT_SECRET=test-only-jwt-secret-with-at-least-32-characters"
})
class DbMigrateRunnerTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OutboxService outboxService;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Test
    void flywayHistoryAndReliabilityTablesAreAvailable() {
        List<Map<String, Object>> history = jdbcTemplate.queryForList(
                "SELECT version, description, success "
                        + "FROM flyway_schema_history ORDER BY installed_rank"
        );

        assertFalse(history.isEmpty(), "Flyway history must not be empty");
        assertTrue(history.stream().allMatch(row -> Boolean.TRUE.equals(row.get("success"))));
        assertTrue(history.stream().anyMatch(row -> "1".equals(row.get("version"))));
        assertTrue(history.stream().anyMatch(row -> "8".equals(row.get("version"))));
        assertTrue(history.stream().anyMatch(row -> "9".equals(row.get("version"))));
        assertTrue(history.stream().anyMatch(row -> "10".equals(row.get("version"))));
        assertTrue(history.stream().anyMatch(row -> "11".equals(row.get("version"))));
        assertTrue(history.stream().anyMatch(row -> "12".equals(row.get("version"))));
        assertTrue(history.stream().anyMatch(row -> "13".equals(row.get("version"))));

        assertNotNull(table("payment_transactions"));
        assertNotNull(table("payment_webhook_events"));
        assertNotNull(table("payment_transaction_events"));
        assertNotNull(table("payment_refund_requests"));
        assertNotNull(table("voucher_redemptions"));
        assertNotNull(table("outbox_events"));
        assertNotNull(table("outbox_event_recovery_audits"));
    }

    @Test
    void atomicCaptureAndCompensationColumnsArePresent() {
        Integer columnCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = 'public' "
                        + "AND ("
                        + "(table_name = 'payment_transactions' "
                        + "AND column_name = 'provider_paid_at') "
                        + "OR (table_name = 'orders' "
                        + "AND column_name IN ('idempotency_owner', 'captured_payment_transaction_id')) "
                        + "OR (table_name = 'order_items' "
                        + "AND column_name IN ("
                        + "'stock_compensation_status', 'stock_compensation_error', 'stock_restored_at'))"
                        + ")",
                Integer.class
        );

        assertNotNull(columnCount);
        assertEquals(6, columnCount);
    }

    @Test
    void paymentIdempotencyAndTraceColumnsArePresent() {
        Integer columnCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = 'public' "
                        + "AND ("
                        + "(table_name = 'payment_transactions' "
                        + "AND column_name IN ('request_hash', 'payment_url')) "
                        + "OR (table_name = 'outbox_events' "
                        + "AND column_name = 'correlation_id')"
                        + ")",
                Integer.class
        );

        assertNotNull(columnCount);
        assertEquals(3, columnCount);
    }

    @Test
    void reliabilityIndexesArePresent() {
        Integer indexCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_indexes "
                        + "WHERE schemaname = 'public' "
                        + "AND indexname IN ("
                        + "'uq_orders_idempotency_owner_key', "
                        + "'uq_payment_transactions_provider_reference', "
                        + "'payment_webhook_events_event_key_key', "
                        + "'uq_carts_customer_id', "
                        + "'uq_carts_session_id', "
                        + "'idx_outbox_events_claim', "
                        + "'uq_payment_refund_requests_transaction', "
                        + "'idx_payment_refund_requests_order', "
                        + "'uq_payment_transactions_id_order')",
                Integer.class
        );

        assertNotNull(indexCount);
        assertEquals(9, indexCount);
    }

    @Test
    void financialReferencesAreConstrainedToTheSameOrder() {
        Integer constraintCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_constraint "
                        + "WHERE contype = 'f' "
                        + "AND conname IN ("
                        + "'fk_orders_captured_payment_transaction_order', "
                        + "'fk_payment_refund_requests_transaction_order')",
                Integer.class
        );
        Integer ownerLength = jdbcTemplate.queryForObject(
                "SELECT character_maximum_length "
                        + "FROM information_schema.columns "
                        + "WHERE table_schema = 'public' "
                        + "AND table_name = 'orders' "
                        + "AND column_name = 'idempotency_owner'",
                Integer.class
        );

        assertNotNull(constraintCount);
        assertEquals(2, constraintCount);
        assertNotNull(ownerLength);
        assertEquals(160, ownerLength);
    }

    @Test
    void outboxEnqueueIsAtomicAndIdempotent() {
        String eventKey = "migration-test-" + UUID.randomUUID();
        try {
            var first = outboxService.enqueue(
                    eventKey, "Test", "1", "test.event", Map.of("orderId", 1L));
            var second = outboxService.enqueue(
                    eventKey, "Test", "1", "test.event", Map.of("orderId", 1L));

            assertEquals(first.getId(), second.getId());
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM outbox_events WHERE event_key = ?",
                    Integer.class,
                    eventKey
            );
            assertEquals(1, count);
        } finally {
            outboxEventRepository.findByEventKey(eventKey).ifPresent(outboxEventRepository::delete);
        }
    }

    private String table(String tableName) {
        return jdbcTemplate.queryForObject(
                "SELECT to_regclass(?)",
                String.class,
                "public." + tableName
        );
    }
}
