-- V1: create the Commerce-owned promotion and cart tables.
-- Runtime code only touches the commerce schema. Product facts come from a
-- local snapshot table that is refreshed from the catalog source of truth.

CREATE SCHEMA IF NOT EXISTS commerce;

CREATE TABLE IF NOT EXISTS commerce.product_snapshots (
    product_id BIGINT PRIMARY KEY,
    sku VARCHAR(50) NOT NULL,
    name VARCHAR(300) NOT NULL,
    brand VARCHAR(100),
    category VARCHAR(100),
    price BIGINT NOT NULL,
    old_price BIGINT,
    art VARCHAR(50),
    tint VARCHAR(30),
    stock INT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT true,
    synced_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS commerce.carts (
    id BIGSERIAL PRIMARY KEY,
    customer_id BIGINT,
    session_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT commerce_carts_owner_required
        CHECK (customer_id IS NOT NULL OR session_id IS NOT NULL)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_commerce_carts_customer_id
    ON commerce.carts (customer_id) WHERE customer_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_commerce_carts_session_id
    ON commerce.carts (session_id) WHERE session_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS commerce.cart_items (
    id BIGSERIAL PRIMARY KEY,
    cart_id BIGINT NOT NULL REFERENCES commerce.carts(id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    UNIQUE (cart_id, product_id)
);

CREATE TABLE IF NOT EXISTS commerce.vouchers (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(50) NOT NULL UNIQUE,
    description VARCHAR(255) NOT NULL,
    discount_amount BIGINT NOT NULL DEFAULT 0,
    discount_percent INT DEFAULT 0,
    min_order_amount BIGINT NOT NULL DEFAULT 0,
    is_free_ship BOOLEAN NOT NULL DEFAULT false,
    is_active BOOLEAN NOT NULL DEFAULT true,
    starts_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ,
    max_usage INT,
    max_usage_per_customer INT,
    used_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT commerce_vouchers_max_usage_check
        CHECK (max_usage IS NULL OR max_usage > 0),
    CONSTRAINT commerce_vouchers_max_usage_per_customer_check
        CHECK (max_usage_per_customer IS NULL OR max_usage_per_customer > 0),
    CONSTRAINT commerce_vouchers_validity_window_check
        CHECK (expires_at IS NULL OR starts_at IS NULL OR expires_at > starts_at)
);
CREATE INDEX IF NOT EXISTS idx_commerce_vouchers_code ON commerce.vouchers(code);

CREATE TABLE IF NOT EXISTS commerce.voucher_redemptions (
    id BIGSERIAL PRIMARY KEY,
    voucher_id BIGINT NOT NULL REFERENCES commerce.vouchers(id) ON DELETE CASCADE,
    order_id BIGINT NOT NULL UNIQUE,
    customer_id BIGINT,
    voucher_code VARCHAR(50) NOT NULL,
    discount_amount BIGINT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'RESERVED',
    reserved_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    used_at TIMESTAMPTZ,
    released_at TIMESTAMPTZ,
    CONSTRAINT commerce_voucher_redemptions_status_check
        CHECK (status IN ('RESERVED', 'USED', 'RELEASED'))
);
CREATE INDEX IF NOT EXISTS idx_commerce_voucher_redemptions_voucher
    ON commerce.voucher_redemptions (voucher_id, status);
CREATE INDEX IF NOT EXISTS idx_commerce_voucher_redemptions_customer
    ON commerce.voucher_redemptions (customer_id, voucher_id, status);
