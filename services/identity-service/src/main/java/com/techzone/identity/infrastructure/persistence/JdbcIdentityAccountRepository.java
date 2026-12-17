package com.techzone.identity.infrastructure.persistence;

import com.techzone.identity.domain.exception.EmailAlreadyRegisteredException;
import com.techzone.identity.domain.model.AccountType;
import com.techzone.identity.domain.model.IdentityAccount;
import com.techzone.identity.domain.model.NewCustomerAccount;
import com.techzone.identity.domain.repository.IdentityAccountRepository;
import org.springframework.dao.DuplicateKeyException;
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
public class JdbcIdentityAccountRepository implements IdentityAccountRepository {

    private static final String INTERNAL_COLUMNS =
            "id, email, password_hash, full_name, phone, membership_tier, points, avatar, "
                    + "role, status, last_login_at, created_at";

    private static final String CUSTOMER_COLUMNS =
            "id, email, password_hash, full_name, phone, membership_tier, points, avatar, created_at";

    private static final RowMapper<IdentityAccount> INTERNAL_MAPPER = (rs, rowNum) ->
            new IdentityAccount(
                    rs.getLong("id"),
                    rs.getString("email"),
                    rs.getString("password_hash"),
                    rs.getString("full_name"),
                    rs.getString("phone"),
                    rs.getString("membership_tier"),
                    rs.getInt("points"),
                    rs.getString("avatar"),
                    rs.getString("role"),
                    rs.getString("status"),
                    instant(rs, "last_login_at"),
                    instant(rs, "created_at"),
                    AccountType.INTERNAL
            );

    private static final RowMapper<IdentityAccount> CUSTOMER_MAPPER = (rs, rowNum) ->
            new IdentityAccount(
                    rs.getLong("id"),
                    rs.getString("email"),
                    rs.getString("password_hash"),
                    rs.getString("full_name"),
                    rs.getString("phone"),
                    rs.getString("membership_tier"),
                    rs.getInt("points"),
                    rs.getString("avatar"),
                    "CUSTOMER",
                    null,
                    null,
                    instant(rs, "created_at"),
                    AccountType.CUSTOMER
            );

    private final JdbcTemplate jdbcTemplate;

    public JdbcIdentityAccountRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<IdentityAccount> findInternalByEmail(String email) {
        return first(
                "SELECT " + INTERNAL_COLUMNS + " FROM identity.internal_users WHERE email = ?",
                INTERNAL_MAPPER,
                email
        );
    }

    @Override
    public Optional<IdentityAccount> findCustomerByEmail(String email) {
        return first(
                "SELECT " + CUSTOMER_COLUMNS + " FROM identity.customers WHERE email = ?",
                CUSTOMER_MAPPER,
                email
        );
    }

    @Override
    public Optional<IdentityAccount> findInternalById(Long id) {
        return first(
                "SELECT " + INTERNAL_COLUMNS + " FROM identity.internal_users WHERE id = ?",
                INTERNAL_MAPPER,
                id
        );
    }

    @Override
    public Optional<IdentityAccount> findCustomerById(Long id) {
        return first(
                "SELECT " + CUSTOMER_COLUMNS + " FROM identity.customers WHERE id = ?",
                CUSTOMER_MAPPER,
                id
        );
    }

    @Override
    public List<IdentityAccount> listInternal() {
        return jdbcTemplate.query(
                "SELECT " + INTERNAL_COLUMNS
                        + " FROM identity.internal_users ORDER BY created_at DESC, id DESC",
                INTERNAL_MAPPER);
    }

    @Override
    public boolean existsByEmail(String email) {
        Boolean exists = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1 FROM identity.internal_users WHERE email = ?
                ) OR EXISTS (
                    SELECT 1 FROM identity.customers WHERE email = ?
                )
                """,
                Boolean.class,
                email,
                email
        );
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean existsInternalById(Long id) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM identity.internal_users WHERE id = ?)",
                Boolean.class,
                id);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public IdentityAccount createCustomer(NewCustomerAccount account) {
        Timestamp createdAt = Timestamp.from(account.createdAt());
        Long id;
        try {
            id = jdbcTemplate.queryForObject(
                    """
                    INSERT INTO identity.customers (
                        email, password_hash, full_name, phone,
                        membership_tier, points, created_at, updated_at
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    RETURNING id
                    """,
                    Long.class,
                    account.email(),
                    account.passwordHash(),
                    account.fullName(),
                    account.phone(),
                    account.membershipTier(),
                    account.points(),
                    createdAt,
                    createdAt
            );
        } catch (DuplicateKeyException e) {
            throw new EmailAlreadyRegisteredException("Email đã được đăng ký trong hệ thống");
        }
        if (id == null) {
            throw new IllegalStateException("Không thể tạo tài khoản khách hàng");
        }
        return findCustomerById(id)
                .orElseThrow(() -> new IllegalStateException("Không thể đọc tài khoản vừa tạo"));
    }

    @Override
    public IdentityAccount createInternal(
            String email,
            String passwordHash,
            String fullName,
            String phone,
            String role,
            Instant now
    ) {
        Timestamp createdAt = Timestamp.from(now);
        Long id;
        try {
            id = jdbcTemplate.queryForObject("""
                    INSERT INTO identity.internal_users (
                        email, password_hash, full_name, phone, role, status,
                        created_at, updated_at
                    ) VALUES (?, ?, ?, ?, ?, 'ACTIVE', ?, ?)
                    RETURNING id
                    """,
                    Long.class,
                    email,
                    passwordHash,
                    fullName,
                    phone,
                    role,
                    createdAt,
                    createdAt);
        } catch (DuplicateKeyException e) {
            throw new IllegalStateException("Email đã được sử dụng trong hệ thống");
        }
        if (id == null) {
            throw new IllegalStateException("Không thể tạo tài khoản nhân viên");
        }
        return findInternalById(id)
                .orElseThrow(() -> new IllegalStateException("Không thể đọc tài khoản vừa tạo"));
    }

    @Override
    public IdentityAccount updateInternal(
            Long id,
            String email,
            String fullName,
            String phone,
            String role,
            String passwordHashOrNull
    ) {
        try {
            if (passwordHashOrNull != null) {
                jdbcTemplate.update("""
                        UPDATE identity.internal_users
                           SET email = ?, full_name = ?, phone = ?, role = ?,
                               password_hash = ?, updated_at = now()
                         WHERE id = ?
                        """, email, fullName, phone, role, passwordHashOrNull, id);
            } else {
                jdbcTemplate.update("""
                        UPDATE identity.internal_users
                           SET email = ?, full_name = ?, phone = ?, role = ?,
                               updated_at = now()
                         WHERE id = ?
                        """, email, fullName, phone, role, id);
            }
        } catch (DuplicateKeyException e) {
            throw new IllegalStateException("Email đã được sử dụng trong hệ thống");
        }
        return findInternalById(id)
                .orElseThrow(() -> new IllegalStateException("Không thể đọc tài khoản nhân viên"));
    }

    @Override
    public IdentityAccount updateInternalStatus(Long id, String status) {
        jdbcTemplate.update(
                "UPDATE identity.internal_users SET status = ?, updated_at = now() WHERE id = ?",
                status, id);
        return findInternalById(id)
                .orElseThrow(() -> new IllegalStateException("Không thể đọc tài khoản nhân viên"));
    }

    @Override
    public void deleteInternal(Long id) {
        jdbcTemplate.update("DELETE FROM identity.internal_users WHERE id = ?", id);
    }

    @Override
    public void updateInternalLastLogin(Long id, Instant at) {
        jdbcTemplate.update(
                "UPDATE identity.internal_users SET last_login_at = ?, updated_at = ? WHERE id = ?",
                Timestamp.from(at),
                Timestamp.from(at),
                id
        );
    }

    @Override
    public void adjustCustomerPoints(Long customerId, int delta) {
        // Tier is recalculated atomically from the resulting balance, matching
        // the monolith's addRewardPoints thresholds.
        jdbcTemplate.update("""
                UPDATE identity.customers
                   SET points = GREATEST(points + ?, 0),
                       membership_tier = CASE
                           WHEN GREATEST(points + ?, 0) >= 2000 THEN 'Kim Cương'
                           WHEN GREATEST(points + ?, 0) >= 500 THEN 'Vàng'
                           ELSE 'Bạc'
                       END,
                       updated_at = now()
                 WHERE id = ?
                """,
                delta, delta, delta, customerId);
    }

    private Optional<IdentityAccount> first(String sql, RowMapper<IdentityAccount> mapper, Object argument) {
        return jdbcTemplate.query(sql, mapper, argument).stream().findFirst();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
