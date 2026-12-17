package com.techzone.payment.infrastructure.persistence;

import com.techzone.payment.domain.repository.PaymentOutboxRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

@Repository
public class JdbcPaymentOutboxRepository implements PaymentOutboxRepository {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public JdbcPaymentOutboxRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void enqueue(String eventKey, String aggregateType, String aggregateId,
                        String eventType, Map<String, Object> payload, String correlationId) {
        String json = objectMapper.writeValueAsString(payload);
        jdbcTemplate.update(
                """
                INSERT INTO payment.outbox_events (
                    event_key, aggregate_type, aggregate_id, event_type, payload,
                    status, correlation_id, created_at
                )
                VALUES (?, ?, ?, ?, ?::jsonb, 'PENDING', ?, now())
                ON CONFLICT (event_key) DO NOTHING
                """,
                eventKey, aggregateType, aggregateId, eventType, json, correlationId);
    }
}
