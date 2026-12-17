package com.techzone.orders.infrastructure.persistence;

import com.techzone.orders.domain.model.CatalogProductSnapshot;
import com.techzone.orders.domain.model.InventoryItem;
import com.techzone.orders.domain.repository.InventoryRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.NoSuchElementException;

@Repository
public class JdbcInventoryRepository implements InventoryRepository {

    private static final RowMapper<InventoryItem> MAPPER = (rs, rowNum) -> new InventoryItem(
            rs.getLong("product_id"),
            rs.getString("name"),
            rs.getLong("price"),
            rs.getInt("stock"),
            rs.getBoolean("is_active")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcInventoryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public InventoryItem deductStock(Long productId, int quantity) {
        InventoryItem item = jdbcTemplate.query(
                        """
                        SELECT product_id, name, price, stock, is_active
                          FROM orders.inventory_snapshots
                         WHERE product_id = ?
                           FOR UPDATE
                        """,
                        MAPPER, productId)
                .stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Không tìm thấy sản phẩm có ID: " + productId));
        if (!item.active()) {
            throw new IllegalArgumentException("Sản phẩm hiện đang tạm hết hàng");
        }
        if (item.stock() < quantity) {
            throw new IllegalArgumentException(
                    "Sản phẩm '" + item.name() + "' không đủ số lượng tồn kho");
        }
        jdbcTemplate.update(
                "UPDATE orders.inventory_snapshots SET stock = stock - ?, synced_at = now() WHERE product_id = ?",
                quantity, productId);
        return new InventoryItem(item.productId(), item.name(), item.price(),
                item.stock() - quantity, true);
    }

    @Override
    public void restoreStock(Long productId, int quantity) {
        int updated = jdbcTemplate.update(
                "UPDATE orders.inventory_snapshots SET stock = stock + ?, synced_at = now() WHERE product_id = ?",
                quantity, productId);
        if (updated == 0) {
            throw new NoSuchElementException("Không tìm thấy sản phẩm để hoàn tồn kho");
        }
    }

    @Override
    public void upsertSnapshot(CatalogProductSnapshot snapshot) {
        jdbcTemplate.update(
                """
                INSERT INTO orders.inventory_snapshots (
                    product_id, name, price, stock, is_active, synced_at
                )
                VALUES (?, ?, ?, ?, ?, now())
                ON CONFLICT (product_id) DO UPDATE SET
                    name = EXCLUDED.name,
                    price = EXCLUDED.price,
                    is_active = EXCLUDED.is_active,
                    synced_at = now(),
                    stock = GREATEST(
                        EXCLUDED.stock - COALESCE((
                            SELECT SUM(oi.quantity)
                              FROM orders.order_items oi
                              JOIN orders.orders o ON o.id = oi.order_id
                             WHERE oi.product_id = EXCLUDED.product_id
                               AND oi.stock_restored_at IS NULL
                               AND o.deleted_at IS NULL
                               AND o.status IN ('PENDING', 'CONFIRMED', 'PAID', 'SHIPPING', 'DELIVERED')
                        ), 0),
                        0)
                """,
                snapshot.productId(), snapshot.name(), snapshot.price(),
                Math.max(snapshot.stock(), 0), snapshot.active());
    }

    @Override
    public void markInactive(Long productId) {
        jdbcTemplate.update(
                "UPDATE orders.inventory_snapshots SET is_active = false, synced_at = now() WHERE product_id = ?",
                productId);
    }
}
