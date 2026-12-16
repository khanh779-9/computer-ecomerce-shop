-- V12: make payment capture authoritative, scope checkout idempotency,
-- support per-transaction refunds, and retain recoverable operational state.

-- Provider capture time is required to decide whether a successful payment
-- arrived before or after the order payment deadline.
ALTER TABLE payment_transactions
    ADD COLUMN IF NOT EXISTS provider_paid_at TIMESTAMPTZ;

-- Checkout idempotency is scoped to an authenticated customer or an opaque
-- guest cart session. Legacy rows receive a stable, non-overlapping owner.
ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS idempotency_owner VARCHAR(128),
    ADD COLUMN IF NOT EXISTS captured_payment_transaction_id BIGINT;

UPDATE orders
SET idempotency_owner = CASE
    WHEN customer_id IS NOT NULL THEN 'customer:' || customer_id::TEXT
    ELSE 'legacy-guest:' || id::TEXT
END
WHERE idempotency_owner IS NULL;

ALTER TABLE orders
    ALTER COLUMN idempotency_owner SET NOT NULL;

DROP INDEX IF EXISTS uq_orders_idempotency_key;
CREATE UNIQUE INDEX IF NOT EXISTS uq_orders_idempotency_owner_key
    ON orders (idempotency_owner, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

-- Backfill the accepted capture for legacy PAID orders before adding the
-- foreign key. If multiple captures exist, the earliest is the accepted one;
-- later captures are handled by reconciliation and may require refunds.
UPDATE orders o
SET captured_payment_transaction_id = (
    SELECT MIN(pt.id)
      FROM payment_transactions pt
     WHERE pt.order_id = o.id
       AND pt.status IN ('SUCCEEDED', 'REFUND_REQUIRED')
)
WHERE o.captured_payment_transaction_id IS NULL
  AND o.status IN ('PAID', 'REFUND_REQUIRED', 'SHIPPING', 'DELIVERED');

ALTER TABLE orders
    DROP CONSTRAINT IF EXISTS fk_orders_captured_payment_transaction;
ALTER TABLE orders
    ADD CONSTRAINT fk_orders_captured_payment_transaction
    FOREIGN KEY (captured_payment_transaction_id)
    REFERENCES payment_transactions(id)
    ON DELETE RESTRICT;

-- A refund belongs to a captured transaction, not to an order. One order can
-- legitimately have multiple captured attempts that each need reconciliation.
ALTER TABLE payment_refund_requests
    DROP CONSTRAINT IF EXISTS uq_payment_refund_requests_order;

-- Compensation is tracked per order item. A missing legacy product must not
-- prevent the order from cancelling or releasing its voucher reservation.
ALTER TABLE order_items
    ADD COLUMN IF NOT EXISTS stock_compensation_status VARCHAR(30),
    ADD COLUMN IF NOT EXISTS stock_compensation_error TEXT,
    ADD COLUMN IF NOT EXISTS stock_restored_at TIMESTAMPTZ;

ALTER TABLE order_items
    DROP CONSTRAINT IF EXISTS order_items_stock_compensation_status_check;
ALTER TABLE order_items
    ADD CONSTRAINT order_items_stock_compensation_status_check
    CHECK (
        stock_compensation_status IS NULL
        OR stock_compensation_status IN ('RESTORED', 'MISSING_PRODUCT')
    );

-- Dead-lettered outbox events can be requeued only through an audited admin
-- operation. This table is append-only operational evidence.
CREATE TABLE IF NOT EXISTS outbox_event_recovery_audits (
    id BIGSERIAL PRIMARY KEY,
    event_id BIGINT NOT NULL REFERENCES outbox_events(id) ON DELETE RESTRICT,
    action VARCHAR(30) NOT NULL,
    actor VARCHAR(128) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT outbox_event_recovery_action_check
        CHECK (action IN ('REQUEUE_FAILED'))
);

CREATE INDEX IF NOT EXISTS idx_outbox_event_recovery_audits_event
    ON outbox_event_recovery_audits (event_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_payment_transactions_status_id
    ON payment_transactions (status, id);

CREATE INDEX IF NOT EXISTS idx_orders_captured_payment_transaction
    ON orders (captured_payment_transaction_id)
    WHERE captured_payment_transaction_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_payment_refund_requests_order
    ON payment_refund_requests (order_id, requested_at);
