-- V13: enforce financial reference ownership and widen scoped idempotency owner.
--
-- A captured transaction and a refund request must belong to the same order.
-- The application already validates these relationships; composite foreign
-- keys keep a future code path or manual operation from violating them.

-- The legacy owner prefix plus a 128-character idempotency key needs more
-- than 128 characters. Guest and customer owners are shorter.
ALTER TABLE orders
    ALTER COLUMN idempotency_owner TYPE VARCHAR(160);

-- Refuse to install constraints while existing financial references disagree.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM orders o
          JOIN payment_transactions pt
            ON pt.id = o.captured_payment_transaction_id
         WHERE pt.order_id <> o.id
    ) THEN
        RAISE EXCEPTION
            'Cannot enforce captured payment ownership: order and transaction do not match';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM payment_refund_requests prr
          JOIN payment_transactions pt
            ON pt.id = prr.payment_transaction_id
         WHERE pt.order_id <> prr.order_id
    ) THEN
        RAISE EXCEPTION
            'Cannot enforce refund transaction ownership: order and transaction do not match';
    END IF;
END
$$;

-- PostgreSQL accepts a unique index as the referenced key for a foreign key.
CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_transactions_id_order
    ON payment_transactions (id, order_id);

ALTER TABLE orders
    DROP CONSTRAINT IF EXISTS fk_orders_captured_payment_transaction_order;

ALTER TABLE orders
    ADD CONSTRAINT fk_orders_captured_payment_transaction_order
    FOREIGN KEY (captured_payment_transaction_id, id)
    REFERENCES payment_transactions(id, order_id)
    ON DELETE RESTRICT;

ALTER TABLE payment_refund_requests
    DROP CONSTRAINT IF EXISTS fk_payment_refund_requests_transaction_order;

ALTER TABLE payment_refund_requests
    ADD CONSTRAINT fk_payment_refund_requests_transaction_order
    FOREIGN KEY (payment_transaction_id, order_id)
    REFERENCES payment_transactions(id, order_id)
    ON DELETE RESTRICT;
