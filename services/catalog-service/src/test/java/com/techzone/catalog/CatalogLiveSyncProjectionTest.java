package com.techzone.catalog;

import com.techzone.catalog.application.CatalogProductEventHandler;
import com.techzone.catalog.domain.model.CatalogProductChangedEvent;
import com.techzone.catalog.domain.model.CatalogProjectionResult;
import com.techzone.catalog.domain.repository.CatalogEventAuditRepository;
import com.techzone.catalog.support.CatalogEventFixture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "techzone.messaging.catalog.enabled=false")
class CatalogLiveSyncProjectionTest {

    private static final String EVENT_PREFIX = "test-live-sync-";
    private static final AtomicLong PRODUCT_IDS = new AtomicLong(980000000L);

    @Autowired
    private CatalogProductEventHandler eventHandler;
    @Autowired
    private CatalogEventAuditRepository auditRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    @AfterEach
    void cleanFixtures() {
        jdbcTemplate.update("DELETE FROM catalog.event_conflicts WHERE event_id LIKE ?", EVENT_PREFIX + "%");
        jdbcTemplate.update("DELETE FROM catalog.projection_events WHERE event_id LIKE ?", EVENT_PREFIX + "%");
        jdbcTemplate.update("DELETE FROM catalog.event_rejections WHERE event_id LIKE ?", EVENT_PREFIX + "%");
        jdbcTemplate.update("DELETE FROM catalog.inbox_events WHERE event_id LIKE ?", EVENT_PREFIX + "%");
        jdbcTemplate.update("DELETE FROM catalog.products WHERE id >= ?", PRODUCT_IDS.get() - 1000L);
    }

    @Test
    void duplicateDeliveryIsIdempotent() {
        long productId = PRODUCT_IDS.incrementAndGet();
        CatalogProductChangedEvent event = event(
                productId,
                EVENT_PREFIX + "duplicate-" + productId,
                1,
                "Laptop",
                "UPSERT"
        );

        assertEquals(CatalogProjectionResult.APPLIED, eventHandler.handle(event));
        assertEquals(CatalogProjectionResult.DUPLICATE, eventHandler.handle(event));

        assertEquals(1, count("catalog.products", "id = ?", productId));
        assertEquals(1, count("catalog.inbox_events", "event_id = ?", event.eventId()));
        assertEquals(1, count("catalog.projection_events", "event_id = ?", event.eventId()));
    }

    @Test
    void sameEventIdWithDifferentPayloadIsRejectedAsSemanticConflict() {
        long productId = PRODUCT_IDS.incrementAndGet();
        String eventId = EVENT_PREFIX + "conflict-" + productId;
        CatalogProductChangedEvent original = event(productId, eventId, 1, "Laptop", "UPSERT");
        CatalogProductChangedEvent conflicting = event(productId, eventId, 1, "Different", "UPSERT");

        assertEquals(CatalogProjectionResult.APPLIED, eventHandler.handle(original));
        assertEquals(CatalogProjectionResult.CONFLICT, eventHandler.handle(conflicting));

        assertEquals("Laptop", jdbcTemplate.queryForObject(
                "SELECT name FROM catalog.products WHERE id = ?", String.class, productId));
        assertEquals(1, count("catalog.event_conflicts", "event_id = ?", eventId));
        assertEquals(1, count("catalog.products", "id = ?", productId));
    }

    @Test
    void outOfOrderOlderVersionCannotOverwriteNewerProjection() {
        long productId = PRODUCT_IDS.incrementAndGet();
        CatalogProductChangedEvent newer = event(
                productId, EVENT_PREFIX + "v2-" + productId, 2, "New", "UPSERT");
        CatalogProductChangedEvent older = event(
                productId, EVENT_PREFIX + "v1-" + productId, 1, "Old", "UPSERT");

        assertEquals(CatalogProjectionResult.APPLIED, eventHandler.handle(newer));
        assertEquals(CatalogProjectionResult.STALE, eventHandler.handle(older));

        assertEquals("New", jdbcTemplate.queryForObject(
                "SELECT name FROM catalog.products WHERE id = ?", String.class, productId));
        assertEquals(2L, jdbcTemplate.queryForObject(
                "SELECT source_version FROM catalog.products WHERE id = ?",
                Long.class,
                productId));
    }

    @Test
    void sameSourceVersionWithDifferentEventIdIsRejectedWithoutOverwritingProduct() {
        long productId = PRODUCT_IDS.incrementAndGet();
        CatalogProductChangedEvent original = event(
                productId, EVENT_PREFIX + "same-version-a-" + productId, 1, "Laptop", "UPSERT");
        CatalogProductChangedEvent conflicting = event(
                productId, EVENT_PREFIX + "same-version-b-" + productId, 1, "Different", "UPSERT");

        assertEquals(CatalogProjectionResult.APPLIED, eventHandler.handle(original));
        assertEquals(CatalogProjectionResult.CONFLICT, eventHandler.handle(conflicting));

        assertEquals("Laptop", jdbcTemplate.queryForObject(
                "SELECT name FROM catalog.products WHERE id = ?", String.class, productId));
        assertEquals("REJECTED", jdbcTemplate.queryForObject(
                "SELECT status FROM catalog.inbox_events WHERE event_id = ?",
                String.class,
                conflicting.eventId()));
        assertEquals(1, count(
                "catalog.event_conflicts", "event_id = ?", conflicting.eventId()));
    }

    @Test
    void deactivateOperationAlwaysRemovesProductFromActiveReadModel() {
        long productId = PRODUCT_IDS.incrementAndGet();
        CatalogProductChangedEvent event = event(
                productId, EVENT_PREFIX + "deactivate-" + productId, 1, "Laptop", "DEACTIVATE");

        assertEquals(CatalogProjectionResult.APPLIED, eventHandler.handle(event));

        assertFalse(jdbcTemplate.queryForObject(
                "SELECT is_active FROM catalog.products WHERE id = ?",
                Boolean.class,
                productId));
    }

    @Test
    void failedProjectionCanBeRetriedFromDurableFailureMarker() {
        long productId = PRODUCT_IDS.incrementAndGet();
        CatalogProductChangedEvent event = event(
                productId, EVENT_PREFIX + "retry-" + productId, 1, "Laptop", "UPSERT");

        auditRepository.recordFailure(event, "temporary database failure");

        assertEquals(CatalogProjectionResult.APPLIED, eventHandler.handle(event));
        assertEquals("PROCESSED", jdbcTemplate.queryForObject(
                "SELECT status FROM catalog.inbox_events WHERE event_id = ?",
                String.class,
                event.eventId()));
    }

    @Test
    void projectionFailureRollsBackInboxAndProductMutationTogether() {
        long productId = PRODUCT_IDS.incrementAndGet();
        CatalogProductChangedEvent invalid = CatalogEventFixture.event(
                objectMapper,
                productId,
                EVENT_PREFIX + "invalid-" + productId,
                1,
                "Laptop",
                "UPSERT",
                "not-json",
                true
        );

        assertThrows(DataAccessException.class, () -> eventHandler.handle(invalid));

        assertEquals(0, count("catalog.inbox_events", "event_id = ?", invalid.eventId()));
        assertEquals(0, count("catalog.products", "id = ?", productId));

        CatalogProductChangedEvent valid = event(
                productId, EVENT_PREFIX + "valid-" + productId, 1, "Laptop", "UPSERT");
        assertEquals(CatalogProjectionResult.APPLIED, eventHandler.handle(valid));
    }

    @Test
    void concurrentVersionsConvergeToHighestSourceVersion() throws Exception {
        long productId = PRODUCT_IDS.incrementAndGet();
        CatalogProductChangedEvent versionOne = event(
                productId, EVENT_PREFIX + "concurrent-v1-" + productId, 1, "Old", "UPSERT");
        CatalogProductChangedEvent versionTwo = event(
                productId, EVENT_PREFIX + "concurrent-v2-" + productId, 2, "New", "UPSERT");

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<CatalogProjectionResult>> futures = new ArrayList<>();
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return eventHandler.handle(versionOne);
            }));
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return eventHandler.handle(versionTwo);
            }));

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            List<CatalogProjectionResult> results = List.of(
                    futures.get(0).get(10, TimeUnit.SECONDS),
                    futures.get(1).get(10, TimeUnit.SECONDS)
            );
            assertTrue(results.contains(CatalogProjectionResult.APPLIED));
            assertEquals(2L, jdbcTemplate.queryForObject(
                    "SELECT source_version FROM catalog.products WHERE id = ?",
                    Long.class,
                    productId));
            assertEquals("New", jdbcTemplate.queryForObject(
                    "SELECT name FROM catalog.products WHERE id = ?", String.class, productId));
        } finally {
            executor.shutdownNow();
        }
    }

    private CatalogProductChangedEvent event(
            long productId,
            String eventId,
            long version,
            String name,
            String operation
    ) {
        return CatalogEventFixture.event(
                objectMapper,
                productId,
                eventId,
                version,
                name,
                operation
        );
    }

    private int count(String table, String condition, Object... arguments) {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE " + condition,
                Integer.class,
                arguments
        );
        return value == null ? 0 : value;
    }
}
