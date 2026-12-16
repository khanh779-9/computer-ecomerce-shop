-- V10: make outbox dispatch safe across multiple instances and persist refunds.
-- A refund is never inferred from an event alone: it is stored as an operator-visible
-- work item until a provider refund adapter confirms that money was returned.

ALTER TABLE outbox_events
    ADD COLUMN IF NOT EXISTS locked_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS locked_by VARCHAR(100);

ALTER TABLE outbox_events
    DROP CONSTRAINT IF EXISTS outbox_events_status_check;

ALTER TABLE outbox_events
    ADD CONSTRAINT outbox_events_status_check
    CHECK (status IN ('PENDING', 'PROCESSING', 'PUBLISHED', 'FAILED'));

CREATE INDEX IF NOT EXISTS idx_outbox_events_claim
    ON outbox_events (available_at, id)
    WHERE status = 'PENDING';

CREATE INDEX IF NOT EXISTS idx_outbox_events_stale_claim
    ON outbox_events (locked_at)
    WHERE status = 'PROCESSING';

ALTER TABLE payment_transactions
    DROP CONSTRAINT IF EXISTS payment_transactions_status_check;

ALTER TABLE payment_transactions
    ADD CONSTRAINT payment_transactions_status_check
    CHECK (status IN ('CREATED', 'PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED', 'REFUND_REQUIRED'));

CREATE TABLE IF NOT EXISTS payment_refund_requests (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES orders(id) ON DELETE RESTRICT,
    payment_transaction_id BIGINT REFERENCES payment_transactions(id) ON DELETE RESTRICT,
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
        CHECK (status IN ('PENDING', 'SUBMITTED', 'COMPLETED', 'FAILED')),
    CONSTRAINT uq_payment_refund_requests_order UNIQUE (order_id)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_refund_requests_transaction
    ON payment_refund_requests (payment_transaction_id)
    WHERE payment_transaction_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_payment_refund_requests_status
    ON payment_refund_requests (status, requested_at);
