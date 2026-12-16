-- V11: make payment-session idempotency explicit and preserve trace context.

-- The request hash detects reuse of an Idempotency-Key with a different
-- payment request. The original signed URL is stored so an identical retry
-- returns the same session instead of silently creating a new one.
ALTER TABLE payment_transactions
    ADD COLUMN IF NOT EXISTS request_hash VARCHAR(64),
    ADD COLUMN IF NOT EXISTS payment_url TEXT;

-- Correlation id is captured when the outbox record is created. It is
-- nullable because legacy rows predate this migration.
ALTER TABLE outbox_events
    ADD COLUMN IF NOT EXISTS correlation_id VARCHAR(128);
