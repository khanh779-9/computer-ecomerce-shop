package com.techzone.engagement.infrastructure.persistence;

import com.techzone.engagement.domain.model.RepairEvent;
import com.techzone.engagement.domain.model.SerialView;
import com.techzone.engagement.domain.model.Warranty;
import com.techzone.engagement.domain.model.WarrantyClaim;
import com.techzone.engagement.domain.repository.WarrantyRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
public class JdbcWarrantyRepository implements WarrantyRepository {

    private static final String SERIAL_SELECT = """
            SELECT s.id, s.serial_number, s.product_id,
                   p.name AS product_name, p.brand AS product_brand, p.category AS product_category,
                   s.customer_id, c.full_name AS customer_name, c.email AS customer_email,
                   c.phone AS customer_phone, s.order_id, s.sold_at, s.created_at
              FROM engagement.product_serials s
              LEFT JOIN engagement.product_snapshots p ON p.product_id = s.product_id
              LEFT JOIN engagement.customer_snapshots c ON c.customer_id = s.customer_id
            """;

    private static final RowMapper<SerialView> SERIAL_MAPPER = (rs, rowNum) -> new SerialView(
            rs.getLong("id"),
            rs.getString("serial_number"),
            nullableLong(rs, "product_id"),
            rs.getString("product_name"),
            rs.getString("product_brand"),
            rs.getString("product_category"),
            nullableLong(rs, "customer_id"),
            rs.getString("customer_name"),
            rs.getString("customer_email"),
            rs.getString("customer_phone"),
            nullableLong(rs, "order_id"),
            instant(rs, "sold_at"),
            instant(rs, "created_at")
    );

    private static final String WARRANTY_COLUMNS =
            "id, serial_id, warranty_months, starts_at, expires_at, status, created_at, updated_at";

    private static final RowMapper<Warranty> WARRANTY_MAPPER = (rs, rowNum) -> new Warranty(
            rs.getLong("id"),
            rs.getLong("serial_id"),
            nullableInt(rs, "warranty_months"),
            instant(rs, "starts_at"),
            instant(rs, "expires_at"),
            rs.getString("status"),
            instant(rs, "created_at"),
            instant(rs, "updated_at")
    );

    private static final String CLAIM_COLUMNS =
            "id, warranty_id, rma_code, issue, status, received_at, resolved_at";

    private static final RowMapper<WarrantyClaim> CLAIM_MAPPER = (rs, rowNum) -> new WarrantyClaim(
            rs.getLong("id"),
            rs.getLong("warranty_id"),
            rs.getString("rma_code"),
            rs.getString("issue"),
            rs.getString("status"),
            instant(rs, "received_at"),
            instant(rs, "resolved_at")
    );

    private static final RowMapper<RepairEvent> EVENT_MAPPER = (rs, rowNum) -> new RepairEvent(
            rs.getLong("id"),
            rs.getLong("claim_id"),
            rs.getInt("step_order"),
            rs.getString("title"),
            rs.getString("description"),
            instant(rs, "event_at"),
            rs.getBoolean("completed")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcWarrantyRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<SerialView> searchSerials(String query) {
        String pattern = "%" + (query == null ? "" : query.trim()) + "%";
        return jdbcTemplate.query(
                SERIAL_SELECT + """
                         WHERE lower(s.serial_number) LIKE lower(?)
                            OR c.phone LIKE ?
                            OR EXISTS (
                                SELECT 1
                                  FROM engagement.warranty_claims wc
                                  JOIN engagement.warranties w ON w.id = wc.warranty_id
                                 WHERE w.serial_id = s.id
                                   AND lower(wc.rma_code) LIKE lower(?)
                            )
                         ORDER BY s.created_at DESC, s.id DESC
                        """,
                SERIAL_MAPPER, pattern, pattern, pattern);
    }

    @Override
    public List<SerialView> findSerialsByCustomer(Long customerId) {
        return jdbcTemplate.query(
                SERIAL_SELECT + " WHERE s.customer_id = ? ORDER BY s.created_at DESC, s.id DESC",
                SERIAL_MAPPER, customerId);
    }

    @Override
    public List<SerialView> findAllSerials() {
        return jdbcTemplate.query(
                SERIAL_SELECT + " ORDER BY s.created_at DESC, s.id DESC",
                SERIAL_MAPPER);
    }

    @Override
    public Optional<SerialView> findSerialByNumber(String serialNumber) {
        return jdbcTemplate.query(
                        SERIAL_SELECT + " WHERE lower(s.serial_number) = lower(?)",
                        SERIAL_MAPPER, serialNumber)
                .stream().findFirst();
    }

    @Override
    public Optional<SerialView> findSerialById(Long serialId) {
        return jdbcTemplate.query(
                        SERIAL_SELECT + " WHERE s.id = ?",
                        SERIAL_MAPPER, serialId)
                .stream().findFirst();
    }

    @Override
    public boolean existsBySerialNumber(String serialNumber) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM engagement.product_serials "
                        + "WHERE lower(serial_number) = lower(?))",
                Boolean.class, serialNumber);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public Long insertSerial(Long productId, String serialNumber, Long orderId, Long customerId,
                             Instant soldAt, Instant now) {
        return jdbcTemplate.queryForObject(
                """
                INSERT INTO engagement.product_serials (
                    product_id, serial_number, order_id, customer_id, sold_at, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class, productId, serialNumber, orderId, customerId,
                timestamp(soldAt), timestamp(now));
    }

    @Override
    public Optional<Warranty> findWarrantyById(Long warrantyId) {
        return jdbcTemplate.query(
                        "SELECT " + WARRANTY_COLUMNS + " FROM engagement.warranties WHERE id = ?",
                        WARRANTY_MAPPER, warrantyId)
                .stream().findFirst();
    }

    @Override
    public Optional<Warranty> findWarrantyBySerialId(Long serialId) {
        return jdbcTemplate.query(
                        "SELECT " + WARRANTY_COLUMNS
                                + " FROM engagement.warranties WHERE serial_id = ?",
                        WARRANTY_MAPPER, serialId)
                .stream().findFirst();
    }

    @Override
    public List<Warranty> findWarrantiesBySerialIds(Collection<Long> serialIds) {
        if (serialIds == null || serialIds.isEmpty()) {
            return List.of();
        }
        String placeholders = serialIds.stream().map(id -> "?").collect(Collectors.joining(","));
        return jdbcTemplate.query(
                "SELECT " + WARRANTY_COLUMNS + " FROM engagement.warranties "
                        + "WHERE serial_id IN (" + placeholders + ")",
                WARRANTY_MAPPER, serialIds.toArray());
    }

    @Override
    public Long insertWarranty(Long serialId, int months, Instant startsAt, Instant expiresAt,
                               String status, Instant now) {
        return jdbcTemplate.queryForObject(
                """
                INSERT INTO engagement.warranties (
                    serial_id, warranty_months, starts_at, expires_at, status, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class, serialId, months, timestamp(startsAt), timestamp(expiresAt),
                status, timestamp(now), timestamp(now));
    }

    @Override
    public void updateWarrantyStatus(Long warrantyId, String status, Instant now) {
        jdbcTemplate.update(
                "UPDATE engagement.warranties SET status = ?, updated_at = ? WHERE id = ?",
                status, timestamp(now), warrantyId);
    }

    @Override
    public List<WarrantyClaim> findClaimsByWarrantyIds(Collection<Long> warrantyIds) {
        if (warrantyIds == null || warrantyIds.isEmpty()) {
            return List.of();
        }
        String placeholders = warrantyIds.stream().map(id -> "?").collect(Collectors.joining(","));
        return jdbcTemplate.query(
                "SELECT " + CLAIM_COLUMNS + " FROM engagement.warranty_claims "
                        + "WHERE warranty_id IN (" + placeholders + ") "
                        + "ORDER BY received_at DESC, id DESC",
                CLAIM_MAPPER, warrantyIds.toArray());
    }

    @Override
    public Optional<WarrantyClaim> findClaimById(Long claimId) {
        return jdbcTemplate.query(
                        "SELECT " + CLAIM_COLUMNS + " FROM engagement.warranty_claims WHERE id = ?",
                        CLAIM_MAPPER, claimId)
                .stream().findFirst();
    }

    @Override
    public boolean existsByRmaCode(String rmaCode) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM engagement.warranty_claims WHERE rma_code = ?)",
                Boolean.class, rmaCode);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public Long insertClaim(Long warrantyId, String rmaCode, String issue, String status,
                            Instant receivedAt) {
        return jdbcTemplate.queryForObject(
                """
                INSERT INTO engagement.warranty_claims (
                    warranty_id, rma_code, issue, status, received_at
                )
                VALUES (?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class, warrantyId, rmaCode, issue, status, timestamp(receivedAt));
    }

    @Override
    public void updateClaimStatus(Long claimId, String status, Instant resolvedAt) {
        jdbcTemplate.update(
                "UPDATE engagement.warranty_claims SET status = ?, resolved_at = ? WHERE id = ?",
                status, timestamp(resolvedAt), claimId);
    }

    @Override
    public int maxStepOrder(Long claimId) {
        Integer max = jdbcTemplate.queryForObject(
                "SELECT COALESCE(MAX(step_order), 0) FROM engagement.warranty_repair_events "
                        + "WHERE claim_id = ?",
                Integer.class, claimId);
        return max != null ? max : 0;
    }

    @Override
    public Long insertRepairEvent(Long claimId, int stepOrder, String title, String description,
                                  Instant eventAt, boolean completed) {
        return jdbcTemplate.queryForObject(
                """
                INSERT INTO engagement.warranty_repair_events (
                    claim_id, step_order, title, description, event_at, completed
                )
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class, claimId, stepOrder, title, description, timestamp(eventAt), completed);
    }

    @Override
    public List<RepairEvent> findEventsByClaimIds(Collection<Long> claimIds) {
        if (claimIds == null || claimIds.isEmpty()) {
            return List.of();
        }
        String placeholders = claimIds.stream().map(id -> "?").collect(Collectors.joining(","));
        return jdbcTemplate.query(
                "SELECT id, claim_id, step_order, title, description, event_at, completed "
                        + "FROM engagement.warranty_repair_events "
                        + "WHERE claim_id IN (" + placeholders + ") "
                        + "ORDER BY claim_id, step_order, id",
                EVENT_MAPPER, claimIds.toArray());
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

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }
}
