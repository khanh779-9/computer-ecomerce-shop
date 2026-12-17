-- V1: create the Payment-owned ledger, webhook inbox, refund queue and outbox.
-- Runtime code only touches the payment schema.

CREATE SCHEMA IF NOT EXISTS payment;

CREATE TABLE IF NOT EXISTS payment.payment_transactions (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL,
    provider VARCHAR(30) NOT NULL,
    idempotency_key VARCHAR(128),
    request_hash VARCHAR(64),
    payment_url TEXT,
    provider_reference VARCHAR(120) NOT NULL,
    provider_transaction_no VARCHAR(120),
    amount BIGINT NOT NULL CHECK (amount >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'VND',
    status VARCHAR(20) NOT NULL DEFAULT 'CREATED',
    bank_code VARCHAR(30),
    expires_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    provider_paid_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT payment_transactions_status_check
        CHECK (status IN ('CREATED', 'PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED', 'REFUND_REQUIRED'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_transactions_provider_reference
    ON payment.payment_transactions (provider, provider_reference);
CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_transactions_provider_transaction_no
    ON payment.payment_transactions (provider, provider_transaction_no)
    WHERE provider_transaction_no IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_transactions_order_idempotency
    ON payment.payment_transactions (order_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_payment_transactions_order
    ON payment.payment_transactions (order_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_payment_transactions_status_id
    ON payment.payment_transactions (status, id);

CREATE TABLE IF NOT EXISTS payment.payment_webhook_events (
    id BIGSERIAL PRIMARY KEY,
    event_key VARCHAR(160) NOT NULL UNIQUE,
    provider VARCHAR(30) NOT NULL,
    provider_reference VARCHAR(120),
    provider_transaction_no VARCHAR(120),
    event_type VARCHAR(20) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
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
    ON payment.payment_webhook_events (status, received_at);

CREATE TABLE IF NOT EXISTS payment.payment_transaction_events (
    id BIGSERIAL PRIMARY KEY,
    payment_transaction_id BIGINT
        REFERENCES payment.payment_transactions(id) ON DELETE SET NULL,
    webhook_event_id BIGINT
        REFERENCES payment.payment_webhook_events(id) ON DELETE SET NULL,
    event_type VARCHAR(40) NOT NULL,
    from_status VARCHAR(20),
    to_status VARCHAR(20),
    details TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_payment_transaction_events_transaction
    ON payment.payment_transaction_events (payment_transaction_id, created_at);

CREATE TABLE IF NOT EXISTS payment.payment_refund_requests (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL,
    payment_transaction_id BIGINT
        REFERENCES payment.payment_transactions(id) ON DELETE RESTRICT,
    provider VARCHAR(30) NOT NULL,
    provider_reference VARCHAR(120),
    amount BIGINT NOT NULL CHECK (amount >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'VND',
    reason VARCHAR(255) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    last_error TEXT,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ,
    CONSTRAINT payment_refund_requests_status_check
        CHECK (status IN ('PENDING', 'SUBMITTED', 'COMPLETED', 'FAILED'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_refund_requests_transaction
    ON payment.payment_refund_requests (payment_transaction_id)
    WHERE payment_transaction_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_payment_refund_requests_status
    ON payment.payment_refund_requests (status, requested_at);
CREATE INDEX IF NOT EXISTS idx_payment_refund_requests_order
    ON payment.payment_refund_requests (order_id, requested_at);

CREATE TABLE IF NOT EXISTS payment.outbox_events (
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
    locked_at TIMESTAMPTZ,
    locked_by VARCHAR(100),
    last_error TEXT,
    correlation_id VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT payment_outbox_status_check
        CHECK (status IN ('PENDING', 'PROCESSING', 'PUBLISHED', 'FAILED'))
);
CREATE INDEX IF NOT EXISTS idx_payment_outbox_pending
    ON payment.outbox_events (status, available_at, id);
