package com.techzone.engagement.infrastructure.persistence;

import com.techzone.engagement.domain.model.WishlistItem;
import com.techzone.engagement.domain.repository.WishlistRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

@Repository
public class JdbcWishlistRepository implements WishlistRepository {

    private static final RowMapper<WishlistItem> MAPPER = (rs, rowNum) -> new WishlistItem(
            rs.getLong("id"),
            rs.getLong("product_id"),
            instant(rs, "created_at"));

    private final JdbcTemplate jdbcTemplate;

    public JdbcWishlistRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<WishlistItem> findByCustomer(Long customerId) {
        return jdbcTemplate.query(
                "SELECT id, product_id, created_at FROM engagement.wishlists "
                        + "WHERE customer_id = ? ORDER BY created_at DESC, id DESC",
                MAPPER, customerId);
    }

    @Override
    public WishlistItem add(Long customerId, Long productId, Instant now) {
        return jdbcTemplate.query(
                        """
                        INSERT INTO engagement.wishlists (customer_id, product_id, created_at)
                        VALUES (?, ?, ?)
                        ON CONFLICT (customer_id, product_id) DO UPDATE
                            SET product_id = EXCLUDED.product_id
                        RETURNING id, product_id, created_at
                        """,
                        MAPPER, customerId, productId, Timestamp.from(now))
                .stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Không thể đọc sản phẩm yêu thích vừa lưu"));
    }

    @Override
    public void remove(Long customerId, Long productId) {
        jdbcTemplate.update(
                "DELETE FROM engagement.wishlists WHERE customer_id = ? AND product_id = ?",
                customerId, productId);
    }

    @Override
    public void clear(Long customerId) {
        jdbcTemplate.update("DELETE FROM engagement.wishlists WHERE customer_id = ?", customerId);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
