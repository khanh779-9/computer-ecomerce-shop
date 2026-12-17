package com.techzone.payment.infrastructure.persistence;

import com.techzone.payment.domain.model.PageResult;
import com.techzone.payment.domain.model.PaymentRefundRequest;
import com.techzone.payment.domain.repository.PaymentRefundRequestRepository;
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
public class JdbcPaymentRefundRequestRepository implements PaymentRefundRequestRepository {

    private static final String COLUMNS =
            "id, order_id, payment_transaction_id, provider, provider_reference, amount, "
                    + "currency, reason, status, last_error, requested_at, updated_at, completed_at";

    private static final RowMapper<PaymentRefundRequest> MAPPER = (rs, rowNum) -> new PaymentRefundRequest(
            rs.getLong("id"),
            rs.getLong("order_id"),
            nullableLong(rs, "payment_transaction_id"),
            rs.getString("provider"),
            rs.getString("provider_reference"),
            nullableLong(rs, "amount"),
            rs.getString("currency"),
            rs.getString("reason"),
            rs.getString("status"),
            rs.getString("last_error"),
            instant(rs, "requested_at"),
            instant(rs, "updated_at"),
            instant(rs, "completed_at")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcPaymentRefundRequestRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<PaymentRefundRequest> findById(Long id) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM payment.payment_refund_requests WHERE id = ?",
                        MAPPER, id)
                .stream().findFirst();
    }

    @Override
    public List<PaymentRefundRequest> findPending() {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM payment.payment_refund_requests "
                        + "WHERE status = 'PENDING' ORDER BY requested_at, id",
                MAPPER);
    }

    @Override
    public PageResult<PaymentRefundRequest> findPage(String status, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (status != null) {
            where.append(" AND status = ?");
            args.add(status);
        }
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment.payment_refund_requests" + where,
                Long.class, args.toArray());
        long totalElements = total != null ? total : 0L;
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add(safePage * safeSize);
        List<PaymentRefundRequest> rows = jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM payment.payment_refund_requests" + where
                        + " ORDER BY requested_at DESC, id DESC LIMIT ? OFFSET ?",
                MAPPER, pageArgs.toArray());
        int totalPages = (int) ((totalElements + safeSize - 1) / safeSize);
        return new PageResult<>(rows, safePage, safeSize, totalElements, totalPages);
    }

    @Override
    public void insertPending(Long orderId, Long paymentTransactionId, String provider,
                              String providerReference, Long amount, String reason, Instant now) {
        jdbcTemplate.update(
                """
                INSERT INTO payment.payment_refund_requests (
                    order_id, payment_transaction_id, provider, provider_reference,
                    amount, currency, reason, status, requested_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, 'VND', ?, 'PENDING', ?, ?)
                ON CONFLICT DO NOTHING
                """,
                orderId, paymentTransactionId, provider, providerReference, amount, reason,
                Timestamp.from(now), Timestamp.from(now));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }
}
