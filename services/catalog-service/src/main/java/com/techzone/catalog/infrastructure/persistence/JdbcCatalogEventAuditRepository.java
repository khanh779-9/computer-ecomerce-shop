package com.techzone.catalog.infrastructure.persistence;

import com.techzone.catalog.domain.model.CatalogProductChangedEvent;
import com.techzone.catalog.domain.repository.CatalogEventAuditRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Durable audit adapter for failed and rejected broker deliveries. */
@Component
public class JdbcCatalogEventAuditRepository implements CatalogEventAuditRepository {

    private static final int MAX_ERROR_LENGTH = 2000;
    private static final int MAX_REASON_LENGTH = 500;

    private final NamedParameterJdbcTemplate namedJdbcTemplate;

    public JdbcCatalogEventAuditRepository(JdbcTemplate jdbcTemplate) {
        this.namedJdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(CatalogProductChangedEvent event, String error) {
        namedJdbcTemplate.update("""
                INSERT INTO catalog.inbox_events (
                    consumer, event_id, event_type, event_version, payload_hash,
                    canonical_payload, status, received_at, error_message
                ) VALUES (
                    :consumer, :eventId, :eventType, :eventVersion, :payloadHash,
                    :canonicalPayload, 'FAILED', now(), :errorMessage
                )
                ON CONFLICT (consumer, event_id) DO UPDATE SET
                    status = 'FAILED',
                    error_message = EXCLUDED.error_message
                WHERE catalog.inbox_events.status <> 'PROCESSED'
                  AND catalog.inbox_events.payload_hash = EXCLUDED.payload_hash
                """, new MapSqlParameterSource()
                .addValue("consumer", JdbcCatalogProductProjectionRepository.CONSUMER)
                .addValue("eventId", event.eventId())
                .addValue("eventType", event.eventType())
                .addValue("eventVersion", event.eventVersion())
                .addValue("payloadHash", event.payloadHash())
                .addValue("canonicalPayload", event.canonicalPayload())
                .addValue("errorMessage", truncate(error, MAX_ERROR_LENGTH)));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRejection(
            String eventId,
            String eventType,
            String payloadHash,
            String correlationId,
            String reason
    ) {
        namedJdbcTemplate.update("""
                INSERT INTO catalog.event_rejections (
                    consumer, event_id, event_type, payload_hash,
                    correlation_id, reason, rejected_at
                ) VALUES (
                    :consumer, :eventId, :eventType, :payloadHash,
                    :correlationId, :reason, now()
                )
                """, new MapSqlParameterSource()
                .addValue("consumer", JdbcCatalogProductProjectionRepository.CONSUMER)
                .addValue("eventId", eventId)
                .addValue("eventType", eventType)
                .addValue("payloadHash", payloadHash)
                .addValue("correlationId", correlationId)
                .addValue("reason", truncate(reason, MAX_REASON_LENGTH)));
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return "Unknown error";
        }
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }
}
