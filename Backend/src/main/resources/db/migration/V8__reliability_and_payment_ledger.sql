-- V8: Reliability hardening, idempotent checkout, voucher reservations,
-- payment ledger/webhook inbox and transactional outbox.

-- Match the JPA entity type used by Product.rating.
ALTER TABLE products
    ALTER COLUMN rating TYPE DOUBLE PRECISION USING rating::double precision;

-- Consolidate duplicate carts before enforcing one cart per owner.
WITH ranked AS (
    SELECT id, customer_id,
           ROW_NUMBER() OVER (PARTITION BY customer_id ORDER BY id) AS rn,
           MIN(id) OVER (PARTITION BY customer_id) AS keeper_id
    FROM carts
    WHERE customer_id IS NOT NULL
), movers AS (
    SELECT id, keeper_id FROM ranked WHERE rn > 1
)
INSERT INTO cart_items (cart_id, product_id, quantity)
SELECT movers.keeper_id, ci.product_id, SUM(ci.quantity)
FROM movers
JOIN cart_items ci ON ci.cart_id = movers.id
GROUP BY movers.keeper_id, ci.product_id
ON CONFLICT (cart_id, product_id)
DO UPDATE SET quantity = cart_items.quantity + EXCLUDED.quantity;

WITH ranked AS (
    SELECT id, customer_id,
           ROW_NUMBER() OVER (PARTITION BY customer_id ORDER BY id) AS rn
    FROM carts
    WHERE customer_id IS NOT NULL
)
DELETE FROM carts c
USING ranked r
WHERE c.id = r.id AND r.rn > 1;

WITH ranked AS (
    SELECT id, session_id,
           ROW_NUMBER() OVER (PARTITION BY session_id ORDER BY id) AS rn,
           MIN(id) OVER (PARTITION BY session_id) AS keeper_id
    FROM carts
    WHERE session_id IS NOT NULL
), movers AS (
    SELECT id, keeper_id FROM ranked WHERE rn > 1
)
INSERT INTO cart_items (cart_id, product_id, quantity)
SELECT movers.keeper_id, ci.product_id, SUM(ci.quantity)
FROM movers
JOIN cart_items ci ON ci.cart_id = movers.id
GROUP BY movers.keeper_id, ci.product_id
ON CONFLICT (cart_id, product_id)
DO UPDATE SET quantity = cart_items.quantity + EXCLUDED.quantity;

WITH ranked AS (
    SELECT id, session_id,
           ROW_NUMBER() OVER (PARTITION BY session_id ORDER BY id) AS rn
    FROM carts
    WHERE session_id IS NOT NULL
)
DELETE FROM carts c
USING ranked r
WHERE c.id = r.id AND r.rn > 1;

-- Customer carts are no longer addressable by an old, client-provided session id.
UPDATE carts
SET session_id = NULL
WHERE customer_id IS NOT NULL;

-- Anonymous carts without a usable identifier are isolated before the owner constraint.
UPDATE carts
SET session_id = 'legacy-' || id
WHERE customer_id IS NULL AND (session_id IS NULL OR btrim(session_id) = '');

ALTER TABLE carts
    ADD CONSTRAINT carts_owner_required CHECK (customer_id IS NOT NULL OR session_id IS NOT NULL);

CREATE UNIQUE INDEX IF NOT EXISTS uq_carts_customer_id
    ON carts (customer_id) WHERE customer_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_carts_session_id
    ON carts (session_id) WHERE session_id IS NOT NULL;

-- Checkout idempotency and exactly-once inventory compensation marker.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(128);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS request_hash CHAR(64);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS stock_restored_at TIMESTAMPTZ;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS payment_deadline_at TIMESTAMPTZ;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

CREATE UNIQUE INDEX IF NOT EXISTS uq_orders_idempotency_key
    ON orders (idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_orders_status_created_at
    ON orders (status, created_at);
CREATE INDEX IF NOT EXISTS idx_orders_payment_deadline
    ON orders (status, payment_deadline_at)
    WHERE status IN ('PENDING', 'CONFIRMED') AND deleted_at IS NULL;

-- Voucher validity windows and usage limits.
ALTER TABLE vouchers ADD COLUMN IF NOT EXISTS starts_at TIMESTAMPTZ;
ALTER TABLE vouchers ADD COLUMN IF NOT EXISTS expires_at TIMESTAMPTZ;
ALTER TABLE vouchers ADD COLUMN IF NOT EXISTS max_usage INT;
ALTER TABLE vouchers ADD COLUMN IF NOT EXISTS max_usage_per_customer INT;
ALTER TABLE vouchers ADD COLUMN IF NOT EXISTS used_count INT NOT NULL DEFAULT 0;

ALTER TABLE vouchers DROP CONSTRAINT IF EXISTS vouchers_max_usage_check;
ALTER TABLE vouchers ADD CONSTRAINT vouchers_max_usage_check
    CHECK (max_usage IS NULL OR max_usage > 0);
ALTER TABLE vouchers DROP CONSTRAINT IF EXISTS vouchers_max_usage_per_customer_check;
ALTER TABLE vouchers ADD CONSTRAINT vouchers_max_usage_per_customer_check
    CHECK (max_usage_per_customer IS NULL OR max_usage_per_customer > 0);
ALTER TABLE vouchers DROP CONSTRAINT IF EXISTS vouchers_validity_window_check;
ALTER TABLE vouchers ADD CONSTRAINT vouchers_validity_window_check
    CHECK (expires_at IS NULL OR starts_at IS NULL OR expires_at > starts_at);

CREATE TABLE IF NOT EXISTS voucher_redemptions (
    id BIGSERIAL PRIMARY KEY,
    voucher_id BIGINT NOT NULL REFERENCES vouchers(id) ON DELETE CASCADE,
    order_id BIGINT NOT NULL UNIQUE REFERENCES orders(id) ON DELETE CASCADE,
    customer_id BIGINT REFERENCES customers(id) ON DELETE SET NULL,
    voucher_code VARCHAR(50) NOT NULL,
    discount_amount BIGINT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'RESERVED',
    reserved_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    used_at TIMESTAMPTZ,
    released_at TIMESTAMPTZ,
    CONSTRAINT voucher_redemptions_status_check
        CHECK (status IN ('RESERVED', 'USED', 'RELEASED'))
);
CREATE INDEX IF NOT EXISTS idx_voucher_redemptions_voucher
    ON voucher_redemptions (voucher_id, status);
CREATE INDEX IF NOT EXISTS idx_voucher_redemptions_customer
    ON voucher_redemptions (customer_id, voucher_id, status);

-- Payment attempt ledger. A provider reference is stable across retries.
CREATE TABLE IF NOT EXISTS payment_transactions (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES orders(id) ON DELETE RESTRICT,
    provider VARCHAR(30) NOT NULL,
    idempotency_key VARCHAR(128),
    provider_reference VARCHAR(120) NOT NULL,
    provider_transaction_no VARCHAR(120),
    amount BIGINT NOT NULL CHECK (amount >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'VND',
    status VARCHAR(20) NOT NULL DEFAULT 'CREATED',
    bank_code VARCHAR(30),
    expires_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT payment_transactions_status_check
        CHECK (status IN ('CREATED', 'PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_transactions_provider_reference
    ON payment_transactions (provider, provider_reference);
CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_transactions_provider_transaction_no
    ON payment_transactions (provider, provider_transaction_no)
    WHERE provider_transaction_no IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_transactions_order_idempotency
    ON payment_transactions (order_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_payment_transactions_order
    ON payment_transactions (order_id, created_at DESC);

-- Webhook inbox: callback and IPN deliveries are deduplicated by event key.
CREATE TABLE IF NOT EXISTS payment_webhook_events (
    id BIGSERIAL PRIMARY KEY,
    event_key VARCHAR(160) NOT NULL UNIQUE,
    provider VARCHAR(30) NOT NULL,
    provider_reference VARCHAR(120),
    provider_transaction_no VARCHAR(120),
    event_type VARCHAR(20) NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'RECEIVED',
    processing_result VARCHAR(80),
    error_message TEXT,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed_at TIMESTAMPTZ,
    CONSTRAINT payment_webhook_events_status_check
        CHECK (status IN ('RECEIVED', 'PROCESSING', 'PROCESSED', 'REJECTED', 'FAILED'))
);
CREATE INDEX IF NOT EXISTS idx_payment_webhook_events_status
    ON payment_webhook_events (status, received_at);

-- Append-only audit trail for payment state changes.
CREATE TABLE IF NOT EXISTS payment_transaction_events (
    id BIGSERIAL PRIMARY KEY,
    payment_transaction_id BIGINT REFERENCES payment_transactions(id) ON DELETE SET NULL,
    webhook_event_id BIGINT REFERENCES payment_webhook_events(id) ON DELETE SET NULL,
    event_type VARCHAR(40) NOT NULL,
    from_status VARCHAR(20),
    to_status VARCHAR(20),
    details TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_payment_transaction_events_transaction
    ON payment_transaction_events (payment_transaction_id, created_at);

-- Transactional outbox: domain changes and event emission commit together.
CREATE TABLE IF NOT EXISTS outbox_events (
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
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT outbox_events_status_check
        CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED'))
);
CREATE INDEX IF NOT EXISTS idx_outbox_events_pending
    ON outbox_events (status, available_at, id);
