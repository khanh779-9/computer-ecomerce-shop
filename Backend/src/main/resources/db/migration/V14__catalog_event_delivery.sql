-- V14: add a monotonic catalog version and isolate external event delivery
-- from the monolith's internal payment/order outbox projection.

ALTER TABLE products
    ADD COLUMN IF NOT EXISTS catalog_version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE outbox_events
    ADD COLUMN IF NOT EXISTS delivery_scope VARCHAR(20) NOT NULL DEFAULT 'INTERNAL',
    ADD COLUMN IF NOT EXISTS event_version INT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS routing_key VARCHAR(120),
    ADD COLUMN IF NOT EXISTS payload_hash VARCHAR(64);

UPDATE outbox_events
   SET delivery_scope = 'INTERNAL',
       event_version = 1
 WHERE delivery_scope IS NULL OR btrim(delivery_scope) = '';

ALTER TABLE outbox_events
    DROP CONSTRAINT IF EXISTS outbox_events_delivery_scope_check;

ALTER TABLE outbox_events
    ADD CONSTRAINT outbox_events_delivery_scope_check
        CHECK (delivery_scope IN ('INTERNAL', 'EXTERNAL'));

ALTER TABLE outbox_events
    DROP CONSTRAINT IF EXISTS outbox_events_event_version_check;

ALTER TABLE outbox_events
    ADD CONSTRAINT outbox_events_event_version_check
        CHECK (event_version > 0);

ALTER TABLE outbox_events
    DROP CONSTRAINT IF EXISTS outbox_events_routing_key_check;

ALTER TABLE outbox_events
    ADD CONSTRAINT outbox_events_routing_key_check
        CHECK (
            (delivery_scope = 'INTERNAL' AND routing_key IS NULL)
            OR (delivery_scope = 'EXTERNAL' AND routing_key IS NOT NULL)
        );

ALTER TABLE outbox_events
    DROP CONSTRAINT IF EXISTS outbox_events_payload_hash_check;

ALTER TABLE outbox_events
    ADD CONSTRAINT outbox_events_payload_hash_check
        CHECK (
            payload_hash IS NULL
            OR payload_hash ~ '^[0-9a-f]{64}$'
        );

ALTER TABLE outbox_events
    DROP CONSTRAINT IF EXISTS outbox_events_external_payload_hash_check;

ALTER TABLE outbox_events
    ADD CONSTRAINT outbox_events_external_payload_hash_check
        CHECK (
            delivery_scope = 'INTERNAL'
            OR (payload_hash IS NOT NULL AND payload_hash ~ '^[0-9a-f]{64}$')
        );

CREATE INDEX IF NOT EXISTS idx_outbox_events_scope_claim
    ON outbox_events (delivery_scope, available_at, id)
    WHERE status = 'PENDING';

CREATE INDEX IF NOT EXISTS idx_outbox_events_scope_stale_claim
    ON outbox_events (delivery_scope, locked_at)
    WHERE status = 'PROCESSING';

CREATE INDEX IF NOT EXISTS idx_products_catalog_version
    ON products (catalog_version)
    WHERE catalog_version > 0;
