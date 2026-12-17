package com.techzone.payment.infrastructure.persistence;

import com.techzone.payment.domain.model.PageResult;
import com.techzone.payment.domain.model.PaymentTransaction;
import com.techzone.payment.domain.repository.PaymentTransactionRepository;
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
public class JdbcPaymentTransactionRepository implements PaymentTransactionRepository {

    private static final String COLUMNS =
            "id, order_id, provider, idempotency_key, request_hash, payment_url, "
                    + "provider_reference, provider_transaction_no, amount, currency, status, "
                    + "bank_code, expires_at, completed_at, provider_paid_at, created_at, updated_at";

    private static final RowMapper<PaymentTransaction> MAPPER = (rs, rowNum) -> new PaymentTransaction(
            rs.getLong("id"),
            rs.getLong("order_id"),
            rs.getString("provider"),
            rs.getString("idempotency_key"),
            rs.getString("request_hash"),
            rs.getString("payment_url"),
            rs.getString("provider_reference"),
            rs.getString("provider_transaction_no"),
            nullableLong(rs, "amount"),
            rs.getString("currency"),
            rs.getString("status"),
            rs.getString("bank_code"),
            instant(rs, "expires_at"),
            instant(rs, "completed_at"),
            instant(rs, "provider_paid_at"),
            instant(rs, "created_at"),
            instant(rs, "updated_at")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcPaymentTransactionRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<PaymentTransaction> findById(Long id) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM payment.payment_transactions WHERE id = ?",
                        MAPPER, id)
                .stream().findFirst();
    }

    @Override
    public List<PaymentTransaction> findByOrderId(Long orderId) {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM payment.payment_transactions "
                        + "WHERE order_id = ? ORDER BY created_at DESC, id DESC",
                MAPPER, orderId);
    }

    @Override
    public PageResult<PaymentTransaction> findPage(String status, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (status != null) {
            where.append(" AND status = ?");
            args.add(status);
        }
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment.payment_transactions" + where,
                Long.class, args.toArray());
        long totalElements = total != null ? total : 0L;
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add(safePage * safeSize);
        List<PaymentTransaction> rows = jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM payment.payment_transactions" + where
                        + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                MAPPER, pageArgs.toArray());
        int totalPages = (int) ((totalElements + safeSize - 1) / safeSize);
        return new PageResult<>(rows, safePage, safeSize, totalElements, totalPages);
    }

    @Override
    public Optional<PaymentTransaction> findByProviderAndProviderReference(String provider, String providerReference) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM payment.payment_transactions "
                                + "WHERE provider = ? AND provider_reference = ?",
                        MAPPER, provider, providerReference)
                .stream().findFirst();
    }

    @Override
    public Optional<PaymentTransaction> findByOrderIdAndIdempotencyKey(Long orderId, String idempotencyKey) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM payment.payment_transactions "
                                + "WHERE order_id = ? AND idempotency_key = ?",
                        MAPPER, orderId, idempotencyKey)
                .stream().findFirst();
    }

    @Override
    public Optional<PaymentTransaction> findByIdForUpdate(Long id) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM payment.payment_transactions WHERE id = ? FOR UPDATE",
                        MAPPER, id)
                .stream().findFirst();
    }

    @Override
    public PaymentTransaction insert(PaymentTransaction t) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO payment.payment_transactions (
                    order_id, provider, idempotency_key, request_hash, payment_url,
                    provider_reference, provider_transaction_no, amount, currency, status,
                    bank_code, expires_at, completed_at, provider_paid_at, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                t.orderId(), t.provider(), t.idempotencyKey(), t.requestHash(), t.paymentUrl(),
                t.providerReference(), t.providerTransactionNo(), t.amount(), t.currency(),
                t.status(), t.bankCode(), timestamp(t.expiresAt()), timestamp(t.completedAt()),
                timestamp(t.providerPaidAt()), timestamp(t.createdAt()), timestamp(t.updatedAt()));
        return findById(id).orElseThrow(() -> new IllegalStateException("Không thể đọc giao dịch vừa tạo"));
    }

    @Override
    public PaymentTransaction update(PaymentTransaction t) {
        jdbcTemplate.update(
                """
                UPDATE payment.payment_transactions
                   SET request_hash = ?, payment_url = ?, provider_transaction_no = ?,
                       amount = ?, currency = ?, status = ?, bank_code = ?, expires_at = ?,
                       completed_at = ?, provider_paid_at = ?, updated_at = ?
                 WHERE id = ?
                """,
                t.requestHash(), t.paymentUrl(), t.providerTransactionNo(), t.amount(),
                t.currency(), t.status(), t.bankCode(), timestamp(t.expiresAt()),
                timestamp(t.completedAt()), timestamp(t.providerPaidAt()),
                timestamp(t.updatedAt()), t.id());
        return findById(t.id()).orElseThrow(() -> new IllegalStateException("Không thể đọc giao dịch vừa cập nhật"));
    }

    @Override
    public void acquireIdempotencyLock(String lockKey) {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> null, lockKey);
    }

    @Override
    public void acquireProviderReferenceLock(String lockKey) {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> null, lockKey);
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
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
