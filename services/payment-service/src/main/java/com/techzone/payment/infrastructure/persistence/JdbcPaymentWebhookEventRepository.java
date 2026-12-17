package com.techzone.payment.infrastructure.persistence;

import com.techzone.payment.domain.model.PageResult;
import com.techzone.payment.domain.model.PaymentWebhookEvent;
import com.techzone.payment.domain.repository.PaymentWebhookEventRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public class JdbcPaymentWebhookEventRepository implements PaymentWebhookEventRepository {

    private static final String COLUMNS =
            "id, event_key, provider, provider_reference, provider_transaction_no, "
                    + "event_type, payload_hash, payload, status, processing_result, "
                    + "error_message, received_at, processed_at";

    private static final RowMapper<PaymentWebhookEvent> MAPPER = (rs, rowNum) -> new PaymentWebhookEvent(
            rs.getLong("id"),
            rs.getString("event_key"),
            rs.getString("provider"),
            rs.getString("provider_reference"),
            rs.getString("provider_transaction_no"),
            rs.getString("event_type"),
            rs.getString("payload_hash"),
            rs.getString("payload"),
            rs.getString("status"),
            rs.getString("processing_result"),
            rs.getString("error_message"),
            instant(rs, "received_at"),
            instant(rs, "processed_at")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcPaymentWebhookEventRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<PaymentWebhookEvent> findById(Long id) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM payment.payment_webhook_events WHERE id = ?",
                        MAPPER, id)
                .stream().findFirst();
    }

    @Override
    public PageResult<PaymentWebhookEvent> findPage(String status, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (status != null) {
            where.append(" AND status = ?");
            args.add(status);
        }
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment.payment_webhook_events" + where,
                Long.class, args.toArray());
        long totalElements = total != null ? total : 0L;
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add(safePage * safeSize);
        List<PaymentWebhookEvent> rows = jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM payment.payment_webhook_events" + where
                        + " ORDER BY received_at DESC, id DESC LIMIT ? OFFSET ?",
                MAPPER, pageArgs.toArray());
        int totalPages = (int) ((totalElements + safeSize - 1) / safeSize);
        return new PageResult<>(rows, safePage, safeSize, totalElements, totalPages);
    }

    @Override
    public void acquireEventLock(String lockKey) {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> null, lockKey);
    }

    @Override
    public Optional<PaymentWebhookEvent> findByEventKey(String eventKey) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM payment.payment_webhook_events WHERE event_key = ?",
                        MAPPER, eventKey)
                .stream().findFirst();
    }

    @Override
    public PaymentWebhookEvent insert(PaymentWebhookEvent e) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO payment.payment_webhook_events (
                    event_key, provider, provider_reference, provider_transaction_no,
                    event_type, payload_hash, payload, status, processing_result,
                    error_message, received_at, processed_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                e.eventKey(), e.provider(), e.providerReference(), e.providerTransactionNo(),
                e.eventType(), e.payloadHash(), e.payload(), e.status(), e.processingResult(),
                e.errorMessage(), timestamp(e.receivedAt()), timestamp(e.processedAt()));
        return findById(id).orElseThrow(() -> new IllegalStateException("Không thể đọc webhook vừa tạo"));
    }

    @Override
    public PaymentWebhookEvent update(PaymentWebhookEvent e) {
        jdbcTemplate.update(
                """
                UPDATE payment.payment_webhook_events
                   SET status = ?, processing_result = ?, error_message = ?, processed_at = ?
                 WHERE id = ?
                """,
                e.status(), e.processingResult(), e.errorMessage(),
                timestamp(e.processedAt()), e.id());
        return findById(e.id()).orElseThrow(() -> new IllegalStateException("Không thể đọc webhook vừa cập nhật"));
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
