package com.techzone.orders.infrastructure.persistence;

import com.techzone.orders.domain.repository.OutboxRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcOutboxRepository implements OutboxRepository {

    private final JdbcTemplate jdbcTemplate;

    public JdbcOutboxRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void append(String eventKey, String aggregateType, String aggregateId, String eventType,
                       String payloadJson, String correlationId) {
        jdbcTemplate.update(
                """
                INSERT INTO orders.outbox_events (
                    event_key, aggregate_type, aggregate_id, event_type, payload, correlation_id
                )
                VALUES (?, ?, ?, ?, ?::jsonb, ?)
                ON CONFLICT (event_key) DO NOTHING
                """,
                eventKey, aggregateType, aggregateId, eventType, payloadJson, correlationId);
    }
}
