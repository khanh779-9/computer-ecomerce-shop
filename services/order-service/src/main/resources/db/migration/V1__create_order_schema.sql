-- V1: create the Order-owned checkout and lifecycle tables.
-- Runtime code never writes another schema. Inventory is reserved against a
-- local snapshot until Catalog exposes an idempotent reservation protocol;
-- voucher reservations call the Commerce service contract.

CREATE SCHEMA IF NOT EXISTS orders;

CREATE TABLE IF NOT EXISTS orders.inventory_snapshots (
    product_id BIGINT PRIMARY KEY,
    name VARCHAR(300) NOT NULL,
    price BIGINT NOT NULL,
    stock INT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT true,
    synced_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT orders_inventory_stock_nonnegative CHECK (stock >= 0)
);

CREATE TABLE IF NOT EXISTS orders.orders (
    id BIGSERIAL PRIMARY KEY,
    customer_id BIGINT,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    payment_method VARCHAR(50) NOT NULL,
    recipient_name VARCHAR(150) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    address TEXT NOT NULL,
    note TEXT,
    voucher_code VARCHAR(50),
    discount_amount BIGINT NOT NULL DEFAULT 0,
    subtotal BIGINT NOT NULL,
    shipping_fee BIGINT NOT NULL,
    total BIGINT NOT NULL,
    idempotency_key VARCHAR(128),
    idempotency_owner VARCHAR(160) NOT NULL,
    request_hash VARCHAR(64),
    stock_restored_at TIMESTAMPTZ,
    payment_deadline_at TIMESTAMPTZ,
    deleted_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    captured_payment_transaction_id BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT orders_status_check CHECK (
        status IN ('PENDING', 'CONFIRMED', 'PAID', 'SHIPPING', 'DELIVERED', 'CANCELLED', 'REFUND_REQUIRED')
    )
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_orders_idempotency_owner_key
    ON orders.orders (idempotency_owner, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_orders_customer ON orders.orders (customer_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_status ON orders.orders (status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_payment_deadline
    ON orders.orders (status, payment_deadline_at)
    WHERE status IN ('PENDING', 'CONFIRMED') AND deleted_at IS NULL;

CREATE TABLE IF NOT EXISTS orders.order_items (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES orders.orders(id) ON DELETE CASCADE,
    product_id BIGINT,
    product_name VARCHAR(300) NOT NULL,
    unit_price BIGINT NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    stock_compensation_status VARCHAR(30),
    stock_compensation_error TEXT,
    stock_restored_at TIMESTAMPTZ,
    CONSTRAINT order_items_stock_compensation_status_check CHECK (
        stock_compensation_status IS NULL
        OR stock_compensation_status IN ('RESTORED', 'MISSING_PRODUCT')
    )
);
CREATE INDEX IF NOT EXISTS idx_order_items_order ON orders.order_items (order_id);

CREATE TABLE IF NOT EXISTS orders.outbox_events (
    id BIGSERIAL PRIMARY KEY,
    event_key VARCHAR(160) NOT NULL UNIQUE,
    aggregate_type VARCHAR(60) NOT NULL,
    aggregate_id VARCHAR(80) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    available_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    last_error TEXT,
    correlation_id VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT orders_outbox_status_check CHECK (status IN ('PENDING', 'PROCESSING', 'PUBLISHED', 'FAILED'))
);
CREATE INDEX IF NOT EXISTS idx_orders_outbox_pending
    ON orders.outbox_events (status, available_at, id);
