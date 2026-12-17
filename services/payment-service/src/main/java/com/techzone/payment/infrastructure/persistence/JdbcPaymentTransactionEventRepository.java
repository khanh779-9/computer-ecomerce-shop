package com.techzone.payment.infrastructure.persistence;

import com.techzone.payment.domain.repository.PaymentTransactionEventRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;

@Repository
public class JdbcPaymentTransactionEventRepository implements PaymentTransactionEventRepository {

    private final JdbcTemplate jdbcTemplate;

    public JdbcPaymentTransactionEventRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void insert(Long paymentTransactionId, Long webhookEventId, String eventType,
                       String fromStatus, String toStatus, String details, Instant createdAt) {
        jdbcTemplate.update(
                """
                INSERT INTO payment.payment_transaction_events (
                    payment_transaction_id, webhook_event_id, event_type,
                    from_status, to_status, details, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                paymentTransactionId, webhookEventId, eventType, fromStatus, toStatus,
                details, Timestamp.from(createdAt));
    }
}
