-- V3: add inbox deduplication, monotonic projection metadata and audit trails.

ALTER TABLE catalog.products
    ADD COLUMN IF NOT EXISTS source_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_event_id VARCHAR(160),
    ADD COLUMN IF NOT EXISTS last_event_type VARCHAR(100),
    ADD COLUMN IF NOT EXISTS last_payload_hash VARCHAR(64);

ALTER TABLE catalog.products
    DROP CONSTRAINT IF EXISTS ck_catalog_products_source_version_nonnegative;

ALTER TABLE catalog.products
    ADD CONSTRAINT ck_catalog_products_source_version_nonnegative
        CHECK (source_version >= 0);

CREATE TABLE IF NOT EXISTS catalog.inbox_events (
    id BIGSERIAL PRIMARY KEY,
    consumer VARCHAR(80) NOT NULL,
    event_id VARCHAR(160) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    event_version INT NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    canonical_payload TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'RECEIVED',
    received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed_at TIMESTAMPTZ,
    error_message TEXT,
    CONSTRAINT catalog_inbox_events_version_check CHECK (event_version > 0),
    CONSTRAINT catalog_inbox_events_status_check
        CHECK (status IN ('RECEIVED', 'PROCESSING', 'PROCESSED', 'REJECTED', 'FAILED')),
    CONSTRAINT uq_catalog_inbox_consumer_event UNIQUE (consumer, event_id)
);

CREATE INDEX IF NOT EXISTS idx_catalog_inbox_status_received
    ON catalog.inbox_events (status, received_at);
CREATE INDEX IF NOT EXISTS idx_catalog_inbox_consumer_received
    ON catalog.inbox_events (consumer, received_at DESC);

-- Append-only audit for every projection outcome. A duplicate delivery is
-- represented by the original inbox/audit row and does not create a second
-- projection mutation.
CREATE TABLE IF NOT EXISTS catalog.projection_events (
    id BIGSERIAL PRIMARY KEY,
    consumer VARCHAR(80) NOT NULL,
    event_id VARCHAR(160) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    event_version INT NOT NULL,
    product_id BIGINT NOT NULL,
    source_version BIGINT NOT NULL,
    result VARCHAR(20) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    correlation_id VARCHAR(128),
    occurred_at TIMESTAMPTZ NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    applied_at TIMESTAMPTZ,
    details TEXT,
    CONSTRAINT catalog_projection_events_result_check
        CHECK (result IN ('APPLIED', 'STALE', 'CONFLICT')),
    CONSTRAINT uq_catalog_projection_event
        UNIQUE (consumer, event_id, payload_hash, result)
);

CREATE INDEX IF NOT EXISTS idx_catalog_projection_events_product
    ON catalog.projection_events (product_id, received_at DESC);
CREATE INDEX IF NOT EXISTS idx_catalog_projection_events_result
    ON catalog.projection_events (result, received_at DESC);

-- Semantic conflicts are retained even when the original event was already
-- processed. The unique key makes repeated delivery of the same conflicting
-- payload idempotent.
CREATE TABLE IF NOT EXISTS catalog.event_conflicts (
    id BIGSERIAL PRIMARY KEY,
    consumer VARCHAR(80) NOT NULL,
    event_id VARCHAR(160) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    event_version INT NOT NULL,
    expected_payload_hash VARCHAR(64),
    received_payload_hash VARCHAR(64) NOT NULL,
    expected_canonical_payload TEXT,
    received_canonical_payload TEXT NOT NULL,
    reason VARCHAR(500) NOT NULL,
    correlation_id VARCHAR(128),
    detected_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_catalog_event_conflict
        UNIQUE (consumer, event_id, received_payload_hash)
);

CREATE INDEX IF NOT EXISTS idx_catalog_event_conflicts_detected
    ON catalog.event_conflicts (detected_at DESC);

-- Invalid envelopes are not allowed to poison the projection table. They are
-- rejected to the broker DLQ and retained here for operator investigation.
CREATE TABLE IF NOT EXISTS catalog.event_rejections (
    id BIGSERIAL PRIMARY KEY,
    consumer VARCHAR(80) NOT NULL,
    event_id VARCHAR(160) NOT NULL,
    event_type VARCHAR(100),
    payload_hash VARCHAR(64),
    correlation_id VARCHAR(128),
    reason VARCHAR(500) NOT NULL,
    rejected_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_catalog_event_rejections_rejected
    ON catalog.event_rejections (rejected_at DESC);
