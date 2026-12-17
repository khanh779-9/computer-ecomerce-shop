package com.techzone.catalog.infrastructure.persistence;

import com.techzone.catalog.domain.model.CatalogOutboxEvent;
import com.techzone.catalog.domain.repository.CatalogEventOutboxRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class JdbcCatalogOutboxRepository implements CatalogEventOutboxRepository {

    private final JdbcTemplate jdbcTemplate;

    public JdbcCatalogOutboxRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void enqueue(CatalogOutboxEvent event) {
        jdbcTemplate.update("""
                INSERT INTO catalog.outbox_events (
                    event_id, event_type, event_version, aggregate_type,
                    aggregate_id, routing_key, payload_hash, envelope_json,
                    status, attempts, next_attempt_at, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', 0, now(), now())
                ON CONFLICT (event_id) DO NOTHING
                """,
                event.eventId(),
                event.eventType(),
                event.eventVersion(),
                event.aggregateType(),
                event.aggregateId(),
                event.routingKey(),
                event.payloadHash(),
                event.envelopeJson());
    }
}
