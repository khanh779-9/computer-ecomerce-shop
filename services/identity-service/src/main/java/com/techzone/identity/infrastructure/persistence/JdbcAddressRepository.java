package com.techzone.identity.infrastructure.persistence;

import com.techzone.identity.domain.model.Address;
import com.techzone.identity.domain.repository.AddressRepository;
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
public class JdbcAddressRepository implements AddressRepository {

    private static final String COLUMNS = "id, customer_id, label, recipient_name, phone, "
            + "address_line, province, district, ward, is_default, created_at, updated_at";

    private static final RowMapper<Address> MAPPER = (rs, rowNum) -> new Address(
            rs.getLong("id"),
            rs.getLong("customer_id"),
            rs.getString("label"),
            rs.getString("recipient_name"),
            rs.getString("phone"),
            rs.getString("address_line"),
            rs.getString("province"),
            rs.getString("district"),
            rs.getString("ward"),
            rs.getBoolean("is_default"),
            instant(rs, "created_at"),
            instant(rs, "updated_at")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcAddressRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<Address> findByCustomerId(Long customerId) {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM identity.customer_addresses "
                        + "WHERE customer_id = ? ORDER BY is_default DESC, created_at ASC, id ASC",
                MAPPER, customerId);
    }

    @Override
    public Optional<Address> findByIdAndCustomerId(Long id, Long customerId) {
        return jdbcTemplate.query(
                        "SELECT " + COLUMNS + " FROM identity.customer_addresses "
                                + "WHERE id = ? AND customer_id = ?",
                        MAPPER, id, customerId)
                .stream().findFirst();
    }

    @Override
    public long countByCustomerId(Long customerId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM identity.customer_addresses WHERE customer_id = ?",
                Long.class, customerId);
        return count == null ? 0 : count;
    }

    @Override
    public void clearDefaultForCustomer(Long customerId, Instant now) {
        jdbcTemplate.update(
                "UPDATE identity.customer_addresses SET is_default = false, updated_at = ? "
                        + "WHERE customer_id = ? AND is_default = true",
                Timestamp.from(now), customerId);
    }

    @Override
    public Address insert(Address address) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO identity.customer_addresses (
                    customer_id, label, recipient_name, phone, address_line,
                    province, district, ward, is_default, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                address.customerId(), address.label(), address.recipientName(), address.phone(),
                address.addressLine(), address.province(), address.district(), address.ward(),
                address.isDefault(), Timestamp.from(address.createdAt()),
                Timestamp.from(address.updatedAt()));
        return findByIdAndCustomerId(id, address.customerId())
                .orElseThrow(() -> new IllegalStateException("Không thể đọc địa chỉ vừa tạo"));
    }

    @Override
    public Address update(Address address) {
        jdbcTemplate.update(
                """
                UPDATE identity.customer_addresses
                   SET label = ?, recipient_name = ?, phone = ?, address_line = ?,
                       province = ?, district = ?, ward = ?, is_default = ?, updated_at = ?
                 WHERE id = ? AND customer_id = ?
                """,
                address.label(), address.recipientName(), address.phone(), address.addressLine(),
                address.province(), address.district(), address.ward(), address.isDefault(),
                Timestamp.from(address.updatedAt()), address.id(), address.customerId());
        return findByIdAndCustomerId(address.id(), address.customerId())
                .orElseThrow(() -> new IllegalStateException("Không thể đọc địa chỉ vừa cập nhật"));
    }

    @Override
    public void delete(Long id) {
        jdbcTemplate.update("DELETE FROM identity.customer_addresses WHERE id = ?", id);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
