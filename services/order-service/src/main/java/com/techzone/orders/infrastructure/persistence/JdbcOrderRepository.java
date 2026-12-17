package com.techzone.orders.infrastructure.persistence;

import com.techzone.orders.domain.model.Order;
import com.techzone.orders.domain.model.OrderItem;
import com.techzone.orders.domain.model.OrderStatus;
import com.techzone.orders.domain.model.PageResult;
import com.techzone.orders.domain.repository.OrderRepository;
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
public class JdbcOrderRepository implements OrderRepository {

    private static final String ORDER_COLUMNS =
            "id, customer_id, status, payment_method, recipient_name, phone, address, note, "
                    + "voucher_code, discount_amount, subtotal, shipping_fee, total, "
                    + "idempotency_key, idempotency_owner, request_hash, stock_restored_at, "
                    + "payment_deadline_at, deleted_at, version, captured_payment_transaction_id, "
                    + "created_at, updated_at";

    private static final RowMapper<Order> ORDER_MAPPER = (rs, rowNum) -> new Order(
            rs.getLong("id"),
            nullableLong(rs, "customer_id"),
            OrderStatus.valueOf(rs.getString("status")),
            rs.getString("payment_method"),
            rs.getString("recipient_name"),
            rs.getString("phone"),
            rs.getString("address"),
            rs.getString("note"),
            rs.getString("voucher_code"),
            nullableLong(rs, "discount_amount"),
            nullableLong(rs, "subtotal"),
            nullableLong(rs, "shipping_fee"),
            nullableLong(rs, "total"),
            rs.getString("idempotency_key"),
            rs.getString("idempotency_owner"),
            rs.getString("request_hash"),
            instant(rs, "stock_restored_at"),
            instant(rs, "payment_deadline_at"),
            instant(rs, "deleted_at"),
            rs.getLong("version"),
            nullableLong(rs, "captured_payment_transaction_id"),
            instant(rs, "created_at"),
            instant(rs, "updated_at"),
            List.of()
    );

    private static final RowMapper<OrderItem> ITEM_MAPPER = (rs, rowNum) -> new OrderItem(
            rs.getLong("id"),
            rs.getLong("order_id"),
            nullableLong(rs, "product_id"),
            rs.getString("product_name"),
            nullableLong(rs, "unit_price"),
            rs.getInt("quantity"),
            rs.getString("stock_compensation_status"),
            rs.getString("stock_compensation_error"),
            instant(rs, "stock_restored_at")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcOrderRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void acquireIdempotencyLock(String lockKey) {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> null, lockKey);
    }

    @Override
    public Optional<Order> findByIdempotencyOwnerAndKey(String owner, String key) {
        return jdbcTemplate.query(
                        "SELECT " + ORDER_COLUMNS + " FROM orders.orders "
                                + "WHERE idempotency_owner = ? AND idempotency_key = ?",
                        ORDER_MAPPER, owner, key)
                .stream().findFirst()
                .map(this::withItems);
    }

    @Override
    public Order insert(Order order) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO orders.orders (
                    customer_id, status, payment_method, recipient_name, phone, address, note,
                    voucher_code, discount_amount, subtotal, shipping_fee, total,
                    idempotency_key, idempotency_owner, request_hash, payment_deadline_at,
                    version, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                order.customerId(),
                order.status().name(),
                order.paymentMethod(),
                order.recipientName(),
                order.phone(),
                order.address(),
                order.note(),
                order.voucherCode(),
                order.discountAmount(),
                order.subtotal(),
                order.shippingFee(),
                order.total(),
                order.idempotencyKey(),
                order.idempotencyOwner(),
                order.requestHash(),
                timestamp(order.paymentDeadlineAt()),
                order.version() != null ? order.version() : 0L,
                timestamp(order.createdAt()),
                timestamp(order.updatedAt()));
        List<OrderItem> insertedItems = order.items().stream()
                .map(item -> insertItem(id, item))
                .toList();
        return order.withId(id, insertedItems);
    }

    private OrderItem insertItem(Long orderId, OrderItem item) {
        Long itemId = jdbcTemplate.queryForObject(
                """
                INSERT INTO orders.order_items (order_id, product_id, product_name, unit_price, quantity)
                VALUES (?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                orderId, item.productId(), item.productName(), item.unitPrice(), item.quantity());
        return item.withOrderId(orderId).withId(itemId);
    }

    @Override
    public void update(Order order) {
        jdbcTemplate.update(
                """
                UPDATE orders.orders
                   SET status = ?, voucher_code = ?, discount_amount = ?, subtotal = ?,
                       shipping_fee = ?, total = ?, stock_restored_at = ?,
                       payment_deadline_at = ?, deleted_at = ?, captured_payment_transaction_id = ?,
                       version = version + 1, updated_at = ?
                 WHERE id = ?
                """,
                order.status().name(),
                order.voucherCode(),
                order.discountAmount(),
                order.subtotal(),
                order.shippingFee(),
                order.total(),
                timestamp(order.stockRestoredAt()),
                timestamp(order.paymentDeadlineAt()),
                timestamp(order.deletedAt()),
                order.capturedPaymentTransactionId(),
                timestamp(order.updatedAt()),
                order.id());
        for (OrderItem item : order.items()) {
            if (item.id() == null) {
                continue;
            }
            jdbcTemplate.update(
                    """
                    UPDATE orders.order_items
                       SET stock_compensation_status = ?, stock_compensation_error = ?,
                           stock_restored_at = ?
                     WHERE id = ?
                    """,
                    item.stockCompensationStatus(),
                    item.stockCompensationError(),
                    timestamp(item.stockRestoredAt()),
                    item.id());
        }
    }

    @Override
    public Optional<Order> findByIdForUpdate(Long id) {
        return jdbcTemplate.query(
                        "SELECT " + ORDER_COLUMNS + " FROM orders.orders WHERE id = ? FOR UPDATE",
                        ORDER_MAPPER, id)
                .stream().findFirst()
                .map(this::withItems);
    }

    @Override
    public Optional<Order> findByIdAndDeletedAtIsNull(Long id) {
        return jdbcTemplate.query(
                        "SELECT " + ORDER_COLUMNS + " FROM orders.orders "
                                + "WHERE id = ? AND deleted_at IS NULL",
                        ORDER_MAPPER, id)
                .stream().findFirst()
                .map(this::withItems);
    }

    @Override
    public PageResult<Order> findPage(Long customerId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        long total;
        List<Order> rows;
        if (customerId != null) {
            Long count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM orders.orders WHERE customer_id = ? AND deleted_at IS NULL",
                    Long.class, customerId);
            total = count != null ? count : 0L;
            rows = jdbcTemplate.query(
                    "SELECT " + ORDER_COLUMNS + " FROM orders.orders "
                            + "WHERE customer_id = ? AND deleted_at IS NULL "
                            + "ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                    ORDER_MAPPER, customerId, safeSize, safePage * safeSize);
        } else {
            Long count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM orders.orders WHERE deleted_at IS NULL", Long.class);
            total = count != null ? count : 0L;
            rows = jdbcTemplate.query(
                    "SELECT " + ORDER_COLUMNS + " FROM orders.orders "
                            + "WHERE deleted_at IS NULL ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                    ORDER_MAPPER, safeSize, safePage * safeSize);
        }
        List<Order> content = rows.stream().map(this::withItems).toList();
        int totalPages = (int) ((total + safeSize - 1) / safeSize);
        return new PageResult<>(content, safePage, safeSize, total, totalPages);
    }

    @Override
    public List<Long> findExpiredPaymentCandidates(Instant now, int limit) {
        return jdbcTemplate.queryForList(
                """
                SELECT id FROM orders.orders
                 WHERE status IN ('PENDING', 'CONFIRMED')
                   AND payment_deadline_at IS NOT NULL
                   AND payment_deadline_at < ?
                   AND lower(payment_method) LIKE '%vnpay%'
                   AND deleted_at IS NULL
                 ORDER BY id
                 LIMIT ?
                """,
                Long.class, Timestamp.from(now), limit);
    }

    private Order withItems(Order order) {
        List<OrderItem> items = jdbcTemplate.query(
                "SELECT id, order_id, product_id, product_name, unit_price, quantity, "
                        + "stock_compensation_status, stock_compensation_error, stock_restored_at "
                        + "FROM orders.order_items WHERE order_id = ? ORDER BY id",
                ITEM_MAPPER, order.id());
        return new Order(order.id(), order.customerId(), order.status(), order.paymentMethod(),
                order.recipientName(), order.phone(), order.address(), order.note(),
                order.voucherCode(), order.discountAmount(), order.subtotal(), order.shippingFee(),
                order.total(), order.idempotencyKey(), order.idempotencyOwner(), order.requestHash(),
                order.stockRestoredAt(), order.paymentDeadlineAt(), order.deletedAt(), order.version(),
                order.capturedPaymentTransactionId(), order.createdAt(), order.updatedAt(), items);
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

    @Override
    public boolean hasPurchased(Long customerId, Long productId, Long orderId) {
        Boolean found;
        if (orderId != null) {
            found = jdbcTemplate.queryForObject(
                    """
                    SELECT EXISTS (
                        SELECT 1
                          FROM orders.orders o
                          JOIN orders.order_items oi ON oi.order_id = o.id
                         WHERE o.id = ?
                           AND o.customer_id = ?
                           AND o.deleted_at IS NULL
                           AND oi.product_id = ?
                    )
                    """,
                    Boolean.class, orderId, customerId, productId);
        } else {
            found = jdbcTemplate.queryForObject(
                    """
                    SELECT EXISTS (
                        SELECT 1
                          FROM orders.orders o
                          JOIN orders.order_items oi ON oi.order_id = o.id
                         WHERE o.customer_id = ?
                           AND o.deleted_at IS NULL
                           AND oi.product_id = ?
                    )
                    """,
                    Boolean.class, customerId, productId);
        }
        return Boolean.TRUE.equals(found);
    }

    @Override
    public boolean orderContainsProduct(Long orderId, Long productId) {
        Boolean found = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1
                      FROM orders.orders o
                      JOIN orders.order_items oi ON oi.order_id = o.id
                     WHERE o.id = ?
                       AND o.deleted_at IS NULL
                       AND oi.product_id = ?
                )
                """,
                Boolean.class, orderId, productId);
        return Boolean.TRUE.equals(found);
    }
}
