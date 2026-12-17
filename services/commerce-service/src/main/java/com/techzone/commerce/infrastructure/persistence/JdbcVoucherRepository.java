package com.techzone.commerce.infrastructure.persistence;

import com.techzone.commerce.domain.model.Voucher;
import com.techzone.commerce.domain.model.VoucherRedemption;
import com.techzone.commerce.domain.repository.VoucherRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class JdbcVoucherRepository implements VoucherRepository {

    private static final String COLUMNS =
            "id, code, description, discount_amount, discount_percent, min_order_amount, "
                    + "is_free_ship, is_active, starts_at, expires_at, max_usage, "
                    + "max_usage_per_customer, used_count, created_at";

    private static final RowMapper<Voucher> VOUCHER_MAPPER = (rs, rowNum) -> new Voucher(
            rs.getLong("id"),
            rs.getString("code"),
            rs.getString("description"),
            nullableLong(rs, "discount_amount"),
            nullableInt(rs, "discount_percent"),
            nullableLong(rs, "min_order_amount"),
            rs.getBoolean("is_free_ship"),
            rs.getBoolean("is_active"),
            instant(rs, "starts_at"),
            instant(rs, "expires_at"),
            nullableInt(rs, "max_usage"),
            nullableInt(rs, "max_usage_per_customer"),
            nullableInt(rs, "used_count"),
            instant(rs, "created_at")
    );

    private static final RowMapper<VoucherRedemption> REDEMPTION_MAPPER = (rs, rowNum) -> new VoucherRedemption(
            rs.getLong("id"),
            rs.getLong("voucher_id"),
            rs.getLong("order_id"),
            nullableLong(rs, "customer_id"),
            rs.getString("voucher_code"),
            nullableLong(rs, "discount_amount"),
            rs.getString("status"),
            instant(rs, "reserved_at"),
            instant(rs, "used_at"),
            instant(rs, "released_at")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcVoucherRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<Voucher> findActive() {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM commerce.vouchers WHERE is_active = true ORDER BY id",
                VOUCHER_MAPPER);
    }

    @Override
    public List<Voucher> findAll() {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM commerce.vouchers ORDER BY created_at DESC",
                VOUCHER_MAPPER);
    }

    @Override
    public Optional<Voucher> findByCodeActive(String code) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM commerce.vouchers "
                                + "WHERE lower(code) = lower(?) AND is_active = true",
                        VOUCHER_MAPPER, code)
                .stream().findFirst();
    }

    @Override
    public Optional<Voucher> findByCodeForUpdate(String code) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM commerce.vouchers "
                                + "WHERE lower(code) = lower(?) FOR UPDATE",
                        VOUCHER_MAPPER, code)
                .stream().findFirst();
    }

    @Override
    public Optional<Voucher> findById(Long id) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM commerce.vouchers WHERE id = ?",
                        VOUCHER_MAPPER, id)
                .stream().findFirst();
    }

    @Override
    public Optional<Voucher> findByIdForUpdate(Long id) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM commerce.vouchers WHERE id = ? FOR UPDATE",
                        VOUCHER_MAPPER, id)
                .stream().findFirst();
    }

    @Override
    public boolean existsByCode(String code) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM commerce.vouchers WHERE lower(code) = lower(?))",
                Boolean.class, code);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public Voucher save(Voucher voucher) {
        if (voucher.id() == null) {
            Long id = jdbcTemplate.queryForObject(
                    """
                    INSERT INTO commerce.vouchers (
                        code, description, discount_amount, discount_percent,
                        min_order_amount, is_free_ship, is_active, starts_at, expires_at,
                        max_usage, max_usage_per_customer, used_count, created_at
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    RETURNING id
                    """,
                    Long.class,
                    voucher.code(),
                    voucher.description(),
                    voucher.discountAmount(),
                    voucher.discountPercent(),
                    voucher.minOrderAmount(),
                    voucher.isFreeShip(),
                    voucher.isActive(),
                    timestamp(voucher.startsAt()),
                    timestamp(voucher.expiresAt()),
                    voucher.maxUsage(),
                    voucher.maxUsagePerCustomer(),
                    voucher.usedCount(),
                    timestamp(voucher.createdAt()));
            return findById(id).orElseThrow(() -> new IllegalStateException("Không thể đọc voucher vừa tạo"));
        }
        jdbcTemplate.update(
                """
                UPDATE commerce.vouchers
                   SET code = ?, description = ?, discount_amount = ?, discount_percent = ?,
                       min_order_amount = ?, is_free_ship = ?, is_active = ?, starts_at = ?,
                       expires_at = ?, max_usage = ?, max_usage_per_customer = ?, used_count = ?
                 WHERE id = ?
                """,
                voucher.code(),
                voucher.description(),
                voucher.discountAmount(),
                voucher.discountPercent(),
                voucher.minOrderAmount(),
                voucher.isFreeShip(),
                voucher.isActive(),
                timestamp(voucher.startsAt()),
                timestamp(voucher.expiresAt()),
                voucher.maxUsage(),
                voucher.maxUsagePerCustomer(),
                voucher.usedCount(),
                voucher.id());
        return findById(voucher.id()).orElseThrow(() -> new IllegalStateException("Không thể đọc voucher vừa cập nhật"));
    }

    @Override
    public void incrementUsedCount(Long voucherId) {
        jdbcTemplate.update(
                "UPDATE commerce.vouchers SET used_count = COALESCE(used_count, 0) + 1 WHERE id = ?",
                voucherId);
    }

    @Override
    public long countActiveRedemptions(Long voucherId) {
        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM commerce.voucher_redemptions
                 WHERE voucher_id = ? AND status IN ('RESERVED', 'USED')
                """,
                Long.class, voucherId);
        return count != null ? count : 0L;
    }

    @Override
    public long countActiveCustomerRedemptions(Long voucherId, Long customerId) {
        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM commerce.voucher_redemptions
                 WHERE voucher_id = ? AND customer_id = ? AND status IN ('RESERVED', 'USED')
                """,
                Long.class, voucherId, customerId);
        return count != null ? count : 0L;
    }

    @Override
    public void insertRedemption(Long voucherId, Long orderId, Long customerId, String code,
                                 Long discountAmount, Instant reservedAt) {
        jdbcTemplate.update(
                """
                INSERT INTO commerce.voucher_redemptions (
                    voucher_id, order_id, customer_id, voucher_code,
                    discount_amount, status, reserved_at
                )
                VALUES (?, ?, ?, ?, ?, 'RESERVED', ?)
                """,
                voucherId, orderId, customerId, code, discountAmount, Timestamp.from(reservedAt));
    }

    @Override
    public Optional<VoucherRedemption> findRedemptionByOrderIdForUpdate(Long orderId) {
        return jdbcTemplate.query(
                        """
                        SELECT id, voucher_id, order_id, customer_id, voucher_code,
                               discount_amount, status, reserved_at, used_at, released_at
                          FROM commerce.voucher_redemptions
                         WHERE order_id = ?
                           FOR UPDATE
                        """,
                        REDEMPTION_MAPPER, orderId)
                .stream().findFirst();
    }

    @Override
    public void markRedemptionUsed(Long redemptionId, Instant usedAt) {
        jdbcTemplate.update(
                "UPDATE commerce.voucher_redemptions SET status = 'USED', used_at = ? WHERE id = ?",
                Timestamp.from(usedAt), redemptionId);
    }

    @Override
    public void markRedemptionReleased(Long redemptionId, Instant releasedAt) {
        jdbcTemplate.update(
                "UPDATE commerce.voucher_redemptions SET status = 'RELEASED', released_at = ? WHERE id = ?",
                Timestamp.from(releasedAt), redemptionId);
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
