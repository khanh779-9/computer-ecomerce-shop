-- V4: full Catalog ownership (product writes, gallery, brands, manufacturers,
-- trending searches and transactional outbox).

CREATE SEQUENCE IF NOT EXISTS catalog.products_id_seq;
ALTER TABLE catalog.products ALTER COLUMN id SET DEFAULT nextval('catalog.products_id_seq');
SELECT setval(
    'catalog.products_id_seq',
    COALESCE((SELECT MAX(id) FROM catalog.products), 0) + 1,
    false
);

ALTER TABLE catalog.products
    ADD COLUMN IF NOT EXISTS catalog_version BIGINT NOT NULL DEFAULT 0;
UPDATE catalog.products
   SET catalog_version = GREATEST(catalog_version, source_version)
 WHERE catalog_version < source_version;
ALTER TABLE catalog.products
    DROP CONSTRAINT IF EXISTS ck_catalog_products_catalog_version_positive;
ALTER TABLE catalog.products
    ADD CONSTRAINT ck_catalog_products_catalog_version_positive
        CHECK (catalog_version >= 0);

CREATE TABLE IF NOT EXISTS catalog.product_images (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES catalog.products(id) ON DELETE CASCADE,
    image_url VARCHAR(500) NOT NULL,
    object_key VARCHAR(500),
    alt_text VARCHAR(255),
    sort_order INT NOT NULL DEFAULT 0,
    is_primary BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_catalog_product_images_product
    ON catalog.product_images (product_id, sort_order, id);

CREATE TABLE IF NOT EXISTS catalog.brands (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    slug VARCHAR(100) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_catalog_brands_name_lower
    ON catalog.brands (LOWER(name));
CREATE UNIQUE INDEX IF NOT EXISTS uq_catalog_brands_slug
    ON catalog.brands (slug);

CREATE TABLE IF NOT EXISTS catalog.manufacturers (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    slug VARCHAR(150) NOT NULL,
    website VARCHAR(500),
    contact_email VARCHAR(255),
    phone VARCHAR(30),
    is_active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_catalog_manufacturers_name_lower
    ON catalog.manufacturers (LOWER(name));
CREATE UNIQUE INDEX IF NOT EXISTS uq_catalog_manufacturers_slug
    ON catalog.manufacturers (slug);

CREATE TABLE IF NOT EXISTS catalog.trending_searches (
    term VARCHAR(50) PRIMARY KEY,
    score BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_catalog_trending_score
    ON catalog.trending_searches (score DESC, updated_at DESC);

CREATE TABLE IF NOT EXISTS catalog.outbox_events (
    id BIGSERIAL PRIMARY KEY,
    event_id VARCHAR(160) NOT NULL UNIQUE,
    event_type VARCHAR(100) NOT NULL,
    event_version INT NOT NULL,
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id VARCHAR(100) NOT NULL,
    routing_key VARCHAR(150) NOT NULL,
    payload_hash VARCHAR(64),
    envelope_json TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_error TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    CONSTRAINT ck_catalog_outbox_status
        CHECK (status IN ('PENDING', 'PUBLISHED'))
);
CREATE INDEX IF NOT EXISTS idx_catalog_outbox_pending
    ON catalog.outbox_events (status, next_attempt_at, id);
