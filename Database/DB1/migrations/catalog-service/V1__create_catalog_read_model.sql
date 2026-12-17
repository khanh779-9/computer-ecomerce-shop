-- V1: create the Catalog-owned public read model.
-- The service owns this schema. Cross-schema access is only used by the
-- explicitly transitional V2 backfill and operator scripts.

CREATE SCHEMA IF NOT EXISTS catalog;

CREATE TABLE IF NOT EXISTS catalog.products (
    id BIGINT PRIMARY KEY,
    sku VARCHAR(50) NOT NULL,
    name VARCHAR(300) NOT NULL,
    brand VARCHAR(100),
    category VARCHAR(100),
    brand_id BIGINT,
    category_id BIGINT,
    manufacturer_id BIGINT,
    price BIGINT NOT NULL,
    old_price BIGINT,
    rating DOUBLE PRECISION,
    review_count INT NOT NULL DEFAULT 0,
    sold INT NOT NULL DEFAULT 0,
    stock INT NOT NULL DEFAULT 0,
    art VARCHAR(50),
    tint VARCHAR(30),
    image_url VARCHAR(500),
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    specifications JSONB NOT NULL DEFAULT '{}'::jsonb,
    warranty_months INT NOT NULL DEFAULT 12,
    is_active BOOLEAN NOT NULL DEFAULT true,
    published_at TIMESTAMPTZ,
    source_updated_at TIMESTAMPTZ,
    synced_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_catalog_products_sku UNIQUE (sku),
    CONSTRAINT ck_catalog_products_price_nonnegative CHECK (price >= 0),
    CONSTRAINT ck_catalog_products_review_count_nonnegative CHECK (review_count >= 0),
    CONSTRAINT ck_catalog_products_sold_nonnegative CHECK (sold >= 0),
    CONSTRAINT ck_catalog_products_stock_nonnegative CHECK (stock >= 0),
    CONSTRAINT ck_catalog_products_warranty_nonnegative CHECK (warranty_months >= 0)
);

CREATE INDEX IF NOT EXISTS idx_catalog_products_category
    ON catalog.products(category);
CREATE INDEX IF NOT EXISTS idx_catalog_products_brand
    ON catalog.products(brand);
CREATE INDEX IF NOT EXISTS idx_catalog_products_name_lower
    ON catalog.products(LOWER(name));
CREATE INDEX IF NOT EXISTS idx_catalog_products_active_sold
    ON catalog.products(is_active, sold DESC);
CREATE INDEX IF NOT EXISTS idx_catalog_products_active_created
    ON catalog.products(is_active, created_at DESC);
