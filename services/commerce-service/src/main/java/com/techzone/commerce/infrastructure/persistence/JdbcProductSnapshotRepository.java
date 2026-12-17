package com.techzone.commerce.infrastructure.persistence;

import com.techzone.commerce.domain.model.CartProduct;
import com.techzone.commerce.domain.model.CatalogProductSnapshot;
import com.techzone.commerce.domain.repository.ProductSnapshotRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Repository
public class JdbcProductSnapshotRepository implements ProductSnapshotRepository {

    private static final String COLUMNS =
            "product_id, sku, name, brand, category, price, old_price, art, tint, stock, is_active";

    private static final RowMapper<CartProduct> MAPPER = (rs, rowNum) -> new CartProduct(
            rs.getLong("product_id"),
            rs.getString("sku"),
            rs.getString("name"),
            rs.getString("brand"),
            rs.getString("category"),
            nullableLong(rs, "price"),
            nullableLong(rs, "old_price"),
            rs.getString("art"),
            rs.getString("tint"),
            nullableInt(rs, "stock"),
            rs.getBoolean("is_active")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcProductSnapshotRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<CartProduct> findById(Long productId) {
        if (productId == null) {
            return Optional.empty();
        }
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM commerce.product_snapshots "
                                + "WHERE product_id = ? AND is_active = true",
                        MAPPER,
                        productId)
                .stream()
                .findFirst();
    }

    @Override
    public Map<Long, CartProduct> findAllById(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        String placeholders = productIds.stream().map(id -> "?").collect(Collectors.joining(","));
        Object[] args = productIds.toArray();
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM commerce.product_snapshots "
                                + "WHERE product_id IN (" + placeholders + ") AND is_active = true",
                        MAPPER,
                        args)
                .stream()
                .collect(Collectors.toMap(CartProduct::id, Function.identity(), (left, right) -> left));
    }

    private static final RowMapper<CatalogProductSnapshot> RAW_MAPPER = (rs, rowNum) -> new CatalogProductSnapshot(
            rs.getLong("product_id"),
            rs.getString("sku"),
            rs.getString("name"),
            rs.getString("brand"),
            rs.getString("category"),
            nullableLong(rs, "price"),
            nullableLong(rs, "old_price"),
            rs.getString("art"),
            rs.getString("tint"),
            rs.getInt("stock"),
            rs.getBoolean("is_active")
    );

    @Override
    public Optional<CatalogProductSnapshot> findRaw(Long productId) {
        if (productId == null) {
            return Optional.empty();
        }
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM commerce.product_snapshots WHERE product_id = ?",
                        RAW_MAPPER, productId)
                .stream().findFirst();
    }

    @Override
    public void upsert(CatalogProductSnapshot snapshot) {
        jdbcTemplate.update(
                """
                INSERT INTO commerce.product_snapshots (
                    product_id, sku, name, brand, category, price, old_price,
                    art, tint, stock, is_active, synced_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (product_id) DO UPDATE SET
                    sku = EXCLUDED.sku,
                    name = EXCLUDED.name,
                    brand = EXCLUDED.brand,
                    category = EXCLUDED.category,
                    price = EXCLUDED.price,
                    old_price = EXCLUDED.old_price,
                    art = EXCLUDED.art,
                    tint = EXCLUDED.tint,
                    stock = EXCLUDED.stock,
                    is_active = EXCLUDED.is_active,
                    synced_at = now()
                """,
                snapshot.productId(), snapshot.sku(), snapshot.name(), snapshot.brand(),
                snapshot.category(), snapshot.price(), snapshot.oldPrice(), snapshot.art(),
                snapshot.tint(), snapshot.stock(), snapshot.active());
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
