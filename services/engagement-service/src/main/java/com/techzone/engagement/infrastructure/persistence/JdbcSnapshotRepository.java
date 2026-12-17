package com.techzone.engagement.infrastructure.persistence;

import com.techzone.engagement.domain.model.CustomerSnapshot;
import com.techzone.engagement.domain.model.ProductSnapshot;
import com.techzone.engagement.domain.repository.SnapshotRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
public class JdbcSnapshotRepository implements SnapshotRepository {

    private static final String PRODUCT_COLUMNS = "product_id, name, brand, category, sku, price, "
            + "old_price, rating, review_count, sold, stock, art, tint, image_url, description, is_active";

    private static final RowMapper<ProductSnapshot> PRODUCT_MAPPER = (rs, rowNum) -> new ProductSnapshot(
            rs.getLong("product_id"),
            rs.getString("sku"),
            rs.getString("name"),
            rs.getString("brand"),
            rs.getString("category"),
            rs.getLong("price"),
            nullableLong(rs, "old_price"),
            rs.getDouble("rating"),
            rs.getInt("review_count"),
            rs.getInt("sold"),
            rs.getInt("stock"),
            rs.getString("art"),
            rs.getString("tint"),
            rs.getString("image_url"),
            rs.getString("description"),
            rs.getBoolean("is_active"));

    private static final RowMapper<CustomerSnapshot> CUSTOMER_MAPPER = (rs, rowNum) -> new CustomerSnapshot(
            rs.getLong("customer_id"),
            rs.getString("full_name"),
            rs.getString("email"),
            rs.getString("phone"),
            rs.getString("avatar"),
            rs.getInt("points"));

    private final JdbcTemplate jdbcTemplate;

    public JdbcSnapshotRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<ProductSnapshot> findProduct(Long productId) {
        if (productId == null) {
            return Optional.empty();
        }
        return jdbcTemplate.query(
                        "SELECT " + PRODUCT_COLUMNS
                                + " FROM engagement.product_snapshots WHERE product_id = ?",
                        PRODUCT_MAPPER, productId)
                .stream().findFirst();
    }

    @Override
    public Map<Long, ProductSnapshot> findProductsByIds(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        String placeholders = productIds.stream().map(id -> "?")
                .collect(Collectors.joining(","));
        List<ProductSnapshot> rows = jdbcTemplate.query(
                "SELECT " + PRODUCT_COLUMNS
                        + " FROM engagement.product_snapshots WHERE product_id IN (" + placeholders + ")",
                PRODUCT_MAPPER, productIds.toArray());
        Map<Long, ProductSnapshot> result = new LinkedHashMap<>();
        for (ProductSnapshot row : rows) {
            result.put(row.id(), row);
        }
        return result;
    }

    @Override
    public Optional<CustomerSnapshot> findCustomerById(Long customerId) {
        return jdbcTemplate.query(
                        "SELECT customer_id, full_name, email, phone, avatar, points "
                                + "FROM engagement.customer_snapshots WHERE customer_id = ?",
                        CUSTOMER_MAPPER, customerId)
                .stream().findFirst();
    }

    @Override
    public Optional<CustomerSnapshot> findCustomerByEmail(String email) {
        return jdbcTemplate.query(
                        "SELECT customer_id, full_name, email, phone, avatar, points "
                                + "FROM engagement.customer_snapshots WHERE lower(email) = lower(?)",
                        CUSTOMER_MAPPER, email)
                .stream().findFirst();
    }

    @Override
    public CustomerSnapshot saveCustomer(CustomerSnapshot customer) {
        jdbcTemplate.update(
                """
                INSERT INTO engagement.customer_snapshots (
                    customer_id, full_name, email, phone, avatar, points, synced_at
                )
                VALUES (?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (customer_id) DO UPDATE SET
                    full_name = EXCLUDED.full_name,
                    email = EXCLUDED.email,
                    phone = EXCLUDED.phone,
                    avatar = EXCLUDED.avatar,
                    points = EXCLUDED.points,
                    synced_at = now()
                """,
                customer.id(), customer.fullName(), customer.email(), customer.phone(),
                customer.avatar(), customer.points());
        return customer;
    }

    @Override
    public void upsertProduct(ProductSnapshot product) {
        jdbcTemplate.update(
                """
                INSERT INTO engagement.product_snapshots (
                    product_id, name, brand, category, sku, price, old_price, rating,
                    review_count, sold, stock, art, tint, image_url, description,
                    is_active, synced_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (product_id) DO UPDATE SET
                    name = EXCLUDED.name,
                    brand = EXCLUDED.brand,
                    category = EXCLUDED.category,
                    sku = EXCLUDED.sku,
                    price = EXCLUDED.price,
                    old_price = EXCLUDED.old_price,
                    rating = EXCLUDED.rating,
                    review_count = EXCLUDED.review_count,
                    sold = EXCLUDED.sold,
                    stock = EXCLUDED.stock,
                    art = EXCLUDED.art,
                    tint = EXCLUDED.tint,
                    image_url = EXCLUDED.image_url,
                    description = EXCLUDED.description,
                    is_active = EXCLUDED.is_active,
                    synced_at = now()
                """,
                product.id(), product.name(), product.brand(), product.category(),
                product.sku() == null ? "" : product.sku(), product.price(), product.oldPrice(),
                product.rating(), product.reviewCount(), product.sold(), product.stock(),
                product.art(), product.tint(), product.imageUrl(), product.description(),
                product.active());
    }

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    @Override
    public void updateProductReviewStats(Long productId, double rating, int reviewCount) {
        jdbcTemplate.update(
                """
                UPDATE engagement.product_snapshots
                   SET rating = ?, review_count = ?, synced_at = now()
                 WHERE product_id = ?
                """,
                rating, reviewCount, productId);
    }
}
