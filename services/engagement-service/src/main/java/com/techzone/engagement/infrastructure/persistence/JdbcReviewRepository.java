package com.techzone.engagement.infrastructure.persistence;

import com.techzone.engagement.domain.model.Review;
import com.techzone.engagement.domain.repository.ReviewRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class JdbcReviewRepository implements ReviewRepository {

    private static final String COLUMNS = "id, product_id, customer_id, order_id, user_name, "
            + "user_avatar, rating, title, content, is_verified_purchase, likes_count, status, created_at";

    private static final RowMapper<Review> MAPPER = (rs, rowNum) -> new Review(
            rs.getLong("id"),
            rs.getLong("product_id"),
            nullableLong(rs, "customer_id"),
            nullableLong(rs, "order_id"),
            rs.getString("user_name"),
            rs.getString("user_avatar"),
            rs.getInt("rating"),
            rs.getString("title"),
            rs.getString("content"),
            rs.getBoolean("is_verified_purchase"),
            rs.getInt("likes_count"),
            rs.getString("status"),
            instant(rs, "created_at"));

    private final JdbcTemplate jdbcTemplate;

    public JdbcReviewRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<Review> findApprovedByProduct(Long productId) {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM engagement.reviews "
                        + "WHERE product_id = ? AND status = 'APPROVED' ORDER BY created_at DESC, id DESC",
                MAPPER, productId);
    }

    @Override
    public List<Review> findByCustomer(Long customerId) {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM engagement.reviews "
                        + "WHERE customer_id = ? ORDER BY created_at DESC, id DESC",
                MAPPER, customerId);
    }

    @Override
    public Optional<Review> findById(Long reviewId) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM engagement.reviews WHERE id = ?",
                        MAPPER, reviewId)
                .stream().findFirst();
    }

    @Override
    public long countApprovedByProduct(Long productId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM engagement.reviews WHERE product_id = ? AND status = 'APPROVED'",
                Long.class, productId);
        return count == null ? 0 : count;
    }

    @Override
    public Double averageRating(Long productId) {
        return jdbcTemplate.queryForObject(
                "SELECT AVG(rating) FROM engagement.reviews WHERE product_id = ? AND status = 'APPROVED'",
                Double.class, productId);
    }

    @Override
    public List<long[]> countRatingsByStar(Long productId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT rating, COUNT(*) AS total FROM engagement.reviews "
                        + "WHERE product_id = ? AND status = 'APPROVED' GROUP BY rating",
                productId);
        List<long[]> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object rating = row.get("rating");
            Object total = row.get("total");
            if (rating instanceof Number r && total instanceof Number t) {
                result.add(new long[]{r.longValue(), t.longValue()});
            }
        }
        return result;
    }

    @Override
    public Review insert(Review review) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO engagement.reviews (
                    product_id, customer_id, order_id, user_name, user_avatar,
                    rating, title, content, is_verified_purchase, likes_count,
                    status, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                review.productId(), review.customerId(), review.orderId(), review.userName(),
                review.userAvatar(), review.rating(), review.title(), review.content(),
                review.verifiedPurchase(), review.likesCount(), review.status(),
                Timestamp.from(review.createdAt()), Timestamp.from(review.createdAt()));
        return findById(id).orElseThrow(() -> new IllegalStateException("Không thể đọc đánh giá vừa tạo"));
    }

    @Override
    public Review incrementLikes(Long reviewId) {
        jdbcTemplate.update(
                "UPDATE engagement.reviews SET likes_count = likes_count + 1, updated_at = now() WHERE id = ?",
                reviewId);
        return findById(reviewId).orElseThrow(() -> new IllegalStateException("Không thể đọc đánh giá"));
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
