-- V1: create the Engagement-owned warranty, RMA and notification tables.
-- Runtime code only touches the engagement schema. Product and customer facts
-- come from local snapshots backfilled from the monolith source of truth.

CREATE SCHEMA IF NOT EXISTS engagement;

CREATE TABLE IF NOT EXISTS engagement.product_snapshots (
    product_id BIGINT PRIMARY KEY,
    name VARCHAR(300) NOT NULL,
    brand VARCHAR(100),
    category VARCHAR(100),
    synced_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS engagement.customer_snapshots (
    customer_id BIGINT PRIMARY KEY,
    full_name VARCHAR(150) NOT NULL,
    email VARCHAR(255) NOT NULL,
    phone VARCHAR(20),
    synced_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS engagement.product_serials (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL,
    serial_number VARCHAR(120) NOT NULL UNIQUE,
    order_id BIGINT,
    customer_id BIGINT,
    sold_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_engagement_product_serials_customer
    ON engagement.product_serials (customer_id);

CREATE TABLE IF NOT EXISTS engagement.warranties (
    id BIGSERIAL PRIMARY KEY,
    serial_id BIGINT NOT NULL UNIQUE
        REFERENCES engagement.product_serials(id) ON DELETE CASCADE,
    warranty_months INT NOT NULL DEFAULT 12,
    starts_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_engagement_warranties_status ON engagement.warranties (status);

CREATE TABLE IF NOT EXISTS engagement.warranty_claims (
    id BIGSERIAL PRIMARY KEY,
    warranty_id BIGINT NOT NULL
        REFERENCES engagement.warranties(id) ON DELETE CASCADE,
    rma_code VARCHAR(80) NOT NULL UNIQUE,
    issue TEXT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'RECEIVED',
    received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ,
    CONSTRAINT engagement_claims_status_check
        CHECK (status IN ('RECEIVED', 'DIAGNOSED', 'REPAIRING', 'TESTING', 'RESOLVED'))
);
CREATE INDEX IF NOT EXISTS idx_engagement_claims_rma ON engagement.warranty_claims (rma_code);

CREATE TABLE IF NOT EXISTS engagement.warranty_repair_events (
    id BIGSERIAL PRIMARY KEY,
    claim_id BIGINT NOT NULL
        REFERENCES engagement.warranty_claims(id) ON DELETE CASCADE,
    step_order INT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    event_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed BOOLEAN NOT NULL DEFAULT false,
    UNIQUE (claim_id, step_order)
);

CREATE TABLE IF NOT EXISTS engagement.notifications (
    id BIGSERIAL PRIMARY KEY,
    audience VARCHAR(20) NOT NULL DEFAULT 'CUSTOMER',
    customer_id BIGINT,
    user_id BIGINT,
    type VARCHAR(40) NOT NULL DEFAULT 'GENERAL',
    title VARCHAR(200) NOT NULL,
    message TEXT NOT NULL,
    action_url VARCHAR(500),
    is_read BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at TIMESTAMPTZ,
    CONSTRAINT engagement_notifications_audience_check
        CHECK (audience IN ('CUSTOMER', 'INTERNAL', 'ALL'))
);
CREATE INDEX IF NOT EXISTS idx_engagement_notifications_customer
    ON engagement.notifications (customer_id, is_read);
CREATE INDEX IF NOT EXISTS idx_engagement_notifications_user
    ON engagement.notifications (user_id, is_read);
CREATE INDEX IF NOT EXISTS idx_engagement_notifications_created_at
    ON engagement.notifications (created_at DESC);
