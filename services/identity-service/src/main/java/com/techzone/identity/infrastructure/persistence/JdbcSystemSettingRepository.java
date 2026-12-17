package com.techzone.identity.infrastructure.persistence;

import com.techzone.identity.domain.model.SystemSetting;
import com.techzone.identity.domain.repository.SystemSettingRepository;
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
public class JdbcSystemSettingRepository implements SystemSettingRepository {

    private static final String COLUMNS = "id, setting_key, setting_value, value_type, "
            + "description, is_public, updated_by, created_at, updated_at";

    private static final RowMapper<SystemSetting> MAPPER = (rs, rowNum) -> new SystemSetting(
            rs.getLong("id"),
            rs.getString("setting_key"),
            rs.getString("setting_value"),
            rs.getString("value_type"),
            rs.getString("description"),
            rs.getBoolean("is_public"),
            nullableLong(rs, "updated_by"),
            instant(rs, "created_at"),
            instant(rs, "updated_at")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcSystemSettingRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<SystemSetting> findAllOrdered() {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM identity.system_settings ORDER BY setting_key ASC",
                MAPPER);
    }

    @Override
    public Optional<SystemSetting> findByKey(String key) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM identity.system_settings WHERE setting_key = ?",
                        MAPPER, key)
                .stream().findFirst();
    }

    @Override
    public SystemSetting upsert(SystemSetting setting) {
        jdbcTemplate.update(
                """
                INSERT INTO identity.system_settings (
                    setting_key, setting_value, value_type, description,
                    is_public, updated_by, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (setting_key) DO UPDATE SET
                    setting_value = EXCLUDED.setting_value,
                    value_type = EXCLUDED.value_type,
                    description = EXCLUDED.description,
                    is_public = EXCLUDED.is_public,
                    updated_by = EXCLUDED.updated_by,
                    updated_at = EXCLUDED.updated_at
                """,
                setting.key(), setting.value(), setting.valueType(), setting.description(),
                setting.isPublic(), setting.updatedBy(),
                Timestamp.from(setting.createdAt()), Timestamp.from(setting.updatedAt()));
        return findByKey(setting.key())
                .orElseThrow(() -> new IllegalStateException("Không thể đọc cấu hình vừa lưu"));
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
