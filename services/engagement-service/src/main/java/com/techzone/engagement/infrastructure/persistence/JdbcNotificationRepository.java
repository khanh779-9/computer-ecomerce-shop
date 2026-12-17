package com.techzone.engagement.infrastructure.persistence;

import com.techzone.engagement.domain.model.Notification;
import com.techzone.engagement.domain.repository.NotificationRepository;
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
public class JdbcNotificationRepository implements NotificationRepository {

    private static final String COLUMNS =
            "id, audience, customer_id, user_id, type, title, message, action_url, "
                    + "is_read, created_at, read_at";

    private static final RowMapper<Notification> MAPPER = (rs, rowNum) -> new Notification(
            rs.getLong("id"),
            rs.getString("audience"),
            nullableLong(rs, "customer_id"),
            nullableLong(rs, "user_id"),
            rs.getString("type"),
            rs.getString("title"),
            rs.getString("message"),
            rs.getString("action_url"),
            rs.getBoolean("is_read"),
            instant(rs, "created_at"),
            instant(rs, "read_at")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcNotificationRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<Notification> findForCustomer(Long customerId, boolean unreadOnly) {
        String sql = "SELECT " + COLUMNS + " FROM engagement.notifications "
                + "WHERE customer_id = ?"
                + (unreadOnly ? " AND is_read = false" : "")
                + " ORDER BY created_at DESC, id DESC";
        return jdbcTemplate.query(sql, MAPPER, customerId);
    }

    @Override
    public List<Notification> findRecent(int limit) {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM engagement.notifications "
                        + "ORDER BY created_at DESC, id DESC LIMIT ?",
                MAPPER, limit);
    }

    @Override
    public Optional<Notification> findById(Long id) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM engagement.notifications WHERE id = ?",
                        MAPPER, id)
                .stream().findFirst();
    }

    @Override
    public boolean markRead(Long id, Long customerId, Instant now) {
        int updated = jdbcTemplate.update(
                "UPDATE engagement.notifications SET is_read = true, read_at = ? "
                        + "WHERE id = ? AND customer_id = ? AND is_read = false",
                Timestamp.from(now), id, customerId);
        return updated > 0;
    }

    @Override
    public int markAllRead(Long customerId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE engagement.notifications SET is_read = true, read_at = ? "
                        + "WHERE customer_id = ? AND is_read = false",
                Timestamp.from(now), customerId);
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
