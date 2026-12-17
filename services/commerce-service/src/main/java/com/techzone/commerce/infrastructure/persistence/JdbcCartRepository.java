package com.techzone.commerce.infrastructure.persistence;

import com.techzone.commerce.domain.model.Cart;
import com.techzone.commerce.domain.model.CartItem;
import com.techzone.commerce.domain.repository.CartRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class JdbcCartRepository implements CartRepository {

    private static final RowMapper<Cart> CART_MAPPER = (rs, rowNum) -> new Cart(
            rs.getLong("id"),
            nullableLong(rs, "customer_id"),
            rs.getString("session_id")
    );

    private static final RowMapper<CartItem> ITEM_MAPPER = (rs, rowNum) -> new CartItem(
            rs.getLong("id"),
            rs.getLong("cart_id"),
            rs.getLong("product_id"),
            rs.getInt("quantity")
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcCartRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<Cart> findCustomerCart(Long customerId) {
        return first("SELECT id, customer_id, session_id FROM commerce.carts WHERE customer_id = ?", customerId);
    }

    @Override
    public Optional<Cart> findGuestCart(String sessionId) {
        return first("SELECT id, customer_id, session_id FROM commerce.carts WHERE session_id = ?", sessionId);
    }

    @Override
    public Optional<Cart> findById(Long cartId) {
        return first("SELECT id, customer_id, session_id FROM commerce.carts WHERE id = ?", cartId);
    }

    @Override
    public Cart createCustomerCart(Long customerId, Instant now) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO commerce.carts (customer_id, created_at, updated_at) VALUES (?, ?, ?) RETURNING id",
                Long.class, customerId, Timestamp.from(now), Timestamp.from(now));
        return new Cart(id, customerId, null);
    }

    @Override
    public Cart createGuestCart(String sessionId, Instant now) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO commerce.carts (session_id, created_at, updated_at) VALUES (?, ?, ?) RETURNING id",
                Long.class, sessionId, Timestamp.from(now), Timestamp.from(now));
        return new Cart(id, null, sessionId);
    }

    @Override
    public List<CartItem> findItems(Long cartId) {
        return jdbcTemplate.query(
                "SELECT id, cart_id, product_id, quantity FROM commerce.cart_items WHERE cart_id = ? ORDER BY id",
                ITEM_MAPPER, cartId);
    }

    @Override
    public Optional<CartItem> findItem(Long cartId, Long productId) {
        return jdbcTemplate.query(
                        "SELECT id, cart_id, product_id, quantity FROM commerce.cart_items "
                                + "WHERE cart_id = ? AND product_id = ?",
                        ITEM_MAPPER, cartId, productId)
                .stream().findFirst();
    }

    @Override
    public void addOrUpdateItem(Long cartId, Long productId, int quantity, Instant now) {
        jdbcTemplate.update(
                """
                INSERT INTO commerce.cart_items (cart_id, product_id, quantity)
                VALUES (?, ?, ?)
                ON CONFLICT (cart_id, product_id)
                DO UPDATE SET quantity = EXCLUDED.quantity
                """,
                cartId, productId, quantity);
        touch(cartId, now);
    }

    @Override
    public void updateItemQuantity(Long cartId, Long productId, int quantity, Instant now) {
        jdbcTemplate.update(
                "UPDATE commerce.cart_items SET quantity = ? WHERE cart_id = ? AND product_id = ?",
                quantity, cartId, productId);
        touch(cartId, now);
    }

    @Override
    public void deleteItem(Long cartId, Long productId, Instant now) {
        jdbcTemplate.update(
                "DELETE FROM commerce.cart_items WHERE cart_id = ? AND product_id = ?",
                cartId, productId);
        touch(cartId, now);
    }

    @Override
    public void clearItems(Long cartId, Instant now) {
        jdbcTemplate.update("DELETE FROM commerce.cart_items WHERE cart_id = ?", cartId);
        touch(cartId, now);
    }

    @Override
    public void deleteCart(Long cartId) {
        jdbcTemplate.update("DELETE FROM commerce.carts WHERE id = ?", cartId);
    }

    @Override
    public void convertGuestCart(Long cartId, Long customerId, Instant now) {
        jdbcTemplate.update(
                "UPDATE commerce.carts SET customer_id = ?, session_id = NULL, updated_at = ? WHERE id = ?",
                customerId, Timestamp.from(now), cartId);
    }

    @Override
    public void mergeGuestIntoCustomer(Long customerCartId, Long guestCartId, Instant now) {
        List<CartItem> guestItems = findItems(guestCartId);
        for (CartItem item : guestItems) {
            jdbcTemplate.update(
                    """
                    INSERT INTO commerce.cart_items (cart_id, product_id, quantity)
                    VALUES (?, ?, ?)
                    ON CONFLICT (cart_id, product_id)
                    DO UPDATE SET quantity = commerce.cart_items.quantity + EXCLUDED.quantity
                    """,
                    customerCartId, item.productId(), item.quantity());
        }
        deleteCart(guestCartId);
        touch(customerCartId, now);
    }

    @Override
    public void touch(Long cartId, Instant now) {
        jdbcTemplate.update(
                "UPDATE commerce.carts SET updated_at = ? WHERE id = ?",
                Timestamp.from(now), cartId);
    }

    private Optional<Cart> first(String sql, Object argument) {
        return jdbcTemplate.query(sql, CART_MAPPER, argument).stream().findFirst();
    }

    private static Long nullableLong(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }
}
