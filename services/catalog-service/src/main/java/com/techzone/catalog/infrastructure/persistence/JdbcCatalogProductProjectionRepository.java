package com.techzone.catalog.infrastructure.persistence;

import com.techzone.catalog.domain.model.CatalogProductChangedEvent;
import com.techzone.catalog.domain.model.CatalogProductSnapshot;
import com.techzone.catalog.domain.model.CatalogProjectionResult;
import com.techzone.catalog.domain.repository.CatalogProductProjectionRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;

/**
 * Atomic inbox + read-model projection adapter. The inbox row and product
 * mutation commit together; a per-product advisory lock also serializes the
 * first insert, where a row lock alone cannot protect a missing row.
 */
@Component
public class JdbcCatalogProductProjectionRepository
        implements CatalogProductProjectionRepository {

    static final String CONSUMER = "catalog-product-projection-v1";

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbcTemplate;

    public JdbcCatalogProductProjectionRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.namedJdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Override
    @Transactional
    public CatalogProjectionResult apply(CatalogProductChangedEvent event) {
        MapSqlParameterSource inboxParameters = inboxParameters(event);
        int inserted = namedJdbcTemplate.update("""
                INSERT INTO catalog.inbox_events (
                    consumer, event_id, event_type, event_version, payload_hash,
                    canonical_payload, status, received_at
                ) VALUES (
                    :consumer, :eventId, :eventType, :eventVersion, :payloadHash,
                    :canonicalPayload, 'PROCESSING', now()
                )
                ON CONFLICT (consumer, event_id) DO NOTHING
                """, inboxParameters);

        InboxRow inbox = inserted == 0
                ? lockInbox(event)
                : new InboxRow(
                        event.eventType(),
                        event.eventVersion(),
                        event.payloadHash(),
                        event.canonicalPayload(),
                        "PROCESSING",
                        null);

        if (inserted == 0) {
            if (!sameSemanticEvent(inbox, event)) {
                return recordConflict(
                        event,
                        "EVENT_ID_REUSED_WITH_DIFFERENT_PAYLOAD",
                        inbox.payloadHash(),
                        inbox.canonicalPayload(),
                        event.product().catalogVersion(),
                        false);
            }
            if ("PROCESSED".equals(inbox.status())) {
                return CatalogProjectionResult.DUPLICATE;
            }
            if ("REJECTED".equals(inbox.status())) {
                return recordConflict(
                        event,
                        "EVENT_PREVIOUSLY_REJECTED",
                        inbox.payloadHash(),
                        inbox.canonicalPayload(),
                        event.product().catalogVersion(),
                        false);
            }
            markInboxProcessing(event);
        }

        lockProduct(event.product().id());
        ProjectionState state = findProjectionState(event.product().id());
        long incomingVersion = event.product().catalogVersion();

        if (state != null && state.sourceVersion() > incomingVersion) {
            markInboxProcessed(event);
            recordProjectionEvent(event, CatalogProjectionResult.STALE,
                    state.sourceVersion(), "A newer Catalog source version is already applied");
            return CatalogProjectionResult.STALE;
        }

        if (state != null && state.sourceVersion() == incomingVersion) {
            boolean sameAppliedEvent = Objects.equals(state.lastEventId(), event.eventId())
                    && Objects.equals(state.lastPayloadHash(), event.payloadHash());
            if (sameAppliedEvent) {
                markInboxProcessed(event);
                return CatalogProjectionResult.DUPLICATE;
            }
            return recordConflict(
                    event,
                    "SOURCE_VERSION_REUSED_WITH_DIFFERENT_PAYLOAD",
                    state.lastPayloadHash(),
                    null,
                    state.sourceVersion(),
                    true);
        }

        upsertProduct(event);
        markInboxProcessed(event);
        recordProjectionEvent(event, CatalogProjectionResult.APPLIED,
                incomingVersion, "Catalog projection applied");
        return CatalogProjectionResult.APPLIED;
    }

    private MapSqlParameterSource inboxParameters(CatalogProductChangedEvent event) {
        return new MapSqlParameterSource()
                .addValue("consumer", CONSUMER)
                .addValue("eventId", event.eventId())
                .addValue("eventType", event.eventType())
                .addValue("eventVersion", event.eventVersion())
                .addValue("payloadHash", event.payloadHash())
                .addValue("canonicalPayload", event.canonicalPayload());
    }

    private InboxRow lockInbox(CatalogProductChangedEvent event) {
        List<InboxRow> rows = namedJdbcTemplate.query("""
                SELECT event_type, event_version, payload_hash, canonical_payload,
                       status, error_message
                  FROM catalog.inbox_events
                 WHERE consumer = :consumer
                   AND event_id = :eventId
                 FOR UPDATE
                """, inboxParameters(event), (resultSet, rowNumber) -> new InboxRow(
                resultSet.getString("event_type"),
                resultSet.getInt("event_version"),
                resultSet.getString("payload_hash"),
                resultSet.getString("canonical_payload"),
                resultSet.getString("status"),
                resultSet.getString("error_message")));
        return rows.stream().findFirst().orElseThrow(() -> new IllegalStateException(
                "Không tìm thấy inbox event vừa được insert: " + event.eventId()));
    }

    private boolean sameSemanticEvent(InboxRow inbox, CatalogProductChangedEvent event) {
        return Objects.equals(inbox.eventType(), event.eventType())
                && inbox.eventVersion() == event.eventVersion()
                && Objects.equals(inbox.payloadHash(), event.payloadHash())
                && Objects.equals(inbox.canonicalPayload(), event.canonicalPayload());
    }

    private void markInboxProcessing(CatalogProductChangedEvent event) {
        namedJdbcTemplate.update("""
                UPDATE catalog.inbox_events
                   SET status = 'PROCESSING',
                       error_message = NULL
                 WHERE consumer = :consumer
                   AND event_id = :eventId
                """, new MapSqlParameterSource()
                .addValue("consumer", CONSUMER)
                .addValue("eventId", event.eventId()));
    }

    private void markInboxProcessed(CatalogProductChangedEvent event) {
        namedJdbcTemplate.update("""
                UPDATE catalog.inbox_events
                   SET status = 'PROCESSED',
                       processed_at = now(),
                       error_message = NULL
                 WHERE consumer = :consumer
                   AND event_id = :eventId
                """, new MapSqlParameterSource()
                .addValue("consumer", CONSUMER)
                .addValue("eventId", event.eventId()));
    }

    private void lockProduct(Long productId) {
        jdbcTemplate.query("""
                SELECT pg_advisory_xact_lock(hashtextextended(?, 0))
                """, statement -> statement.setString(1, "catalog-product:" + productId),
                resultSet -> null);
    }

    private ProjectionState findProjectionState(Long productId) {
        List<ProjectionState> rows = namedJdbcTemplate.query("""
                SELECT source_version, last_event_id, last_payload_hash
                  FROM catalog.products
                 WHERE id = :productId
                 FOR UPDATE
                """, new MapSqlParameterSource("productId", productId),
                (resultSet, rowNumber) -> new ProjectionState(
                        resultSet.getLong("source_version"),
                        resultSet.getString("last_event_id"),
                        resultSet.getString("last_payload_hash")));
        return rows.stream().findFirst().orElse(null);
    }

    private void upsertProduct(CatalogProductChangedEvent event) {
        CatalogProductSnapshot product = event.product();
        boolean active = "DEACTIVATE".equals(event.operation()) ? false : product.active();
        int updated = namedJdbcTemplate.update("""
                INSERT INTO catalog.products (
                    id, sku, name, brand, category, brand_id, category_id,
                    manufacturer_id, price, old_price, rating, review_count, sold,
                    stock, art, tint, image_url, description, created_at, updated_at,
                    specifications, warranty_months, is_active, published_at,
                    source_updated_at, synced_at, source_version, last_event_id,
                    last_event_type, last_payload_hash
                ) VALUES (
                    :id, :sku, :name, :brand, :category, :brandId, :categoryId,
                    :manufacturerId, :price, :oldPrice, :rating, :reviewCount, :sold,
                    :stock, :art, :tint, :imageUrl, :description, :createdAt, :updatedAt,
                    COALESCE(NULLIF(CAST(:specifications AS jsonb), 'null'::jsonb), '{}'::jsonb),
                    :warrantyMonths, :active, :publishedAt,
                    :updatedAt, now(), :sourceVersion, :lastEventId,
                    :lastEventType, :lastPayloadHash
                )
                ON CONFLICT (id) DO UPDATE SET
                    sku = EXCLUDED.sku,
                    name = EXCLUDED.name,
                    brand = EXCLUDED.brand,
                    category = EXCLUDED.category,
                    brand_id = EXCLUDED.brand_id,
                    category_id = EXCLUDED.category_id,
                    manufacturer_id = EXCLUDED.manufacturer_id,
                    price = EXCLUDED.price,
                    old_price = EXCLUDED.old_price,
                    rating = EXCLUDED.rating,
                    review_count = EXCLUDED.review_count,
                    sold = EXCLUDED.sold,
                    stock = EXCLUDED.stock,
                    art = EXCLUDED.art,
                    tint = EXCLUDED.tint,
                    image_url = EXCLUDED.image_url,
                    description = EXCLUDED.description,
                    updated_at = EXCLUDED.updated_at,
                    specifications = EXCLUDED.specifications,
                    warranty_months = EXCLUDED.warranty_months,
                    is_active = EXCLUDED.is_active,
                    published_at = EXCLUDED.published_at,
                    source_updated_at = EXCLUDED.source_updated_at,
                    synced_at = now(),
                    source_version = EXCLUDED.source_version,
                    last_event_id = EXCLUDED.last_event_id,
                    last_event_type = EXCLUDED.last_event_type,
                    last_payload_hash = EXCLUDED.last_payload_hash
                WHERE catalog.products.source_version < EXCLUDED.source_version
                """, new MapSqlParameterSource()
                .addValue("id", product.id())
                .addValue("sku", product.sku())
                .addValue("name", product.name())
                .addValue("brand", product.brand())
                .addValue("category", product.category())
                .addValue("brandId", product.brandId())
                .addValue("categoryId", product.categoryId())
                .addValue("manufacturerId", product.manufacturerId())
                .addValue("price", product.price())
                .addValue("oldPrice", product.oldPrice())
                .addValue("rating", product.rating())
                .addValue("reviewCount", product.reviewCount())
                .addValue("sold", product.sold())
                .addValue("stock", product.stock())
                .addValue("art", product.art())
                .addValue("tint", product.tint())
                .addValue("imageUrl", product.imageUrl())
                .addValue("description", product.description())
                .addValue("createdAt", timestamp(product.createdAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("updatedAt", timestamp(product.updatedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("specifications", product.specifications())
                .addValue("warrantyMonths", product.warrantyMonths())
                .addValue("active", active)
                .addValue("publishedAt", timestamp(product.publishedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("sourceVersion", product.catalogVersion())
                .addValue("lastEventId", event.eventId())
                .addValue("lastEventType", event.eventType())
                .addValue("lastPayloadHash", event.payloadHash()));
        if (updated != 1) {
            throw new IllegalStateException(
                    "Không thể cập nhật Catalog product version cho product "
                            + product.id());
        }
    }

    private CatalogProjectionResult recordConflict(
            CatalogProductChangedEvent event,
            String reason,
            String expectedHash,
            String expectedCanonicalPayload,
            long sourceVersion,
            boolean rejectInbox
    ) {
        if (rejectInbox) {
            markInboxRejected(event, reason);
        }
        namedJdbcTemplate.update("""
                INSERT INTO catalog.event_conflicts (
                    consumer, event_id, event_type, event_version,
                    expected_payload_hash, received_payload_hash,
                    expected_canonical_payload, received_canonical_payload,
                    reason, correlation_id, detected_at
                ) VALUES (
                    :consumer, :eventId, :eventType, :eventVersion,
                    :expectedHash, :receivedHash,
                    :expectedCanonicalPayload, :receivedCanonicalPayload,
                    :reason, :correlationId, now()
                )
                ON CONFLICT (consumer, event_id, received_payload_hash) DO NOTHING
                """, new MapSqlParameterSource()
                .addValue("consumer", CONSUMER)
                .addValue("eventId", event.eventId())
                .addValue("eventType", event.eventType())
                .addValue("eventVersion", event.eventVersion())
                .addValue("expectedHash", expectedHash)
                .addValue("receivedHash", event.payloadHash())
                .addValue("expectedCanonicalPayload", expectedCanonicalPayload)
                .addValue("receivedCanonicalPayload", event.canonicalPayload())
                .addValue("reason", reason)
                .addValue("correlationId", event.correlationId()));
        recordProjectionEvent(event, CatalogProjectionResult.CONFLICT,
                sourceVersion, reason);
        return CatalogProjectionResult.CONFLICT;
    }

    private void markInboxRejected(CatalogProductChangedEvent event, String reason) {
        namedJdbcTemplate.update("""
                UPDATE catalog.inbox_events
                   SET status = 'REJECTED',
                       processed_at = now(),
                       error_message = :reason
                 WHERE consumer = :consumer
                   AND event_id = :eventId
                """, new MapSqlParameterSource()
                .addValue("consumer", CONSUMER)
                .addValue("eventId", event.eventId())
                .addValue("reason", reason));
    }

    private void recordProjectionEvent(
            CatalogProductChangedEvent event,
            CatalogProjectionResult result,
            long sourceVersion,
            String details
    ) {
        namedJdbcTemplate.update("""
                INSERT INTO catalog.projection_events (
                    consumer, event_id, event_type, event_version, product_id,
                    source_version, result, payload_hash, correlation_id,
                    occurred_at, received_at, applied_at, details
                ) VALUES (
                    :consumer, :eventId, :eventType, :eventVersion, :productId,
                    :sourceVersion, :result, :payloadHash, :correlationId,
                    :occurredAt, now(), :appliedAt, :details
                )
                ON CONFLICT (consumer, event_id, payload_hash, result) DO NOTHING
                """, new MapSqlParameterSource()
                .addValue("consumer", CONSUMER)
                .addValue("eventId", event.eventId())
                .addValue("eventType", event.eventType())
                .addValue("eventVersion", event.eventVersion())
                .addValue("productId", event.product().id())
                .addValue("sourceVersion", sourceVersion)
                .addValue("result", result.name())
                .addValue("payloadHash", event.payloadHash())
                .addValue("correlationId", event.correlationId())
                .addValue("occurredAt", timestamp(event.occurredAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("appliedAt", result == CatalogProjectionResult.APPLIED
                        ? timestamp(Instant.now())
                        : null, Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("details", details));
    }

    private OffsetDateTime timestamp(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }

    private record InboxRow(
            String eventType,
            int eventVersion,
            String payloadHash,
            String canonicalPayload,
            String status,
            String errorMessage
    ) {
    }

    private record ProjectionState(
            long sourceVersion,
            String lastEventId,
            String lastPayloadHash
    ) {
    }
}
