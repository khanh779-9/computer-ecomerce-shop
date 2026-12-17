-- V3: reviews, wishlists and the extended product snapshot needed by wishlist
-- and review responses. Runtime code only touches the engagement schema.

ALTER TABLE engagement.product_snapshots
    ADD COLUMN IF NOT EXISTS sku VARCHAR(50) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS price BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS old_price BIGINT,
    ADD COLUMN IF NOT EXISTS rating DOUBLE PRECISION NOT NULL DEFAULT 5.0,
    ADD COLUMN IF NOT EXISTS review_count INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS sold INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS stock INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS art VARCHAR(50),
    ADD COLUMN IF NOT EXISTS tint VARCHAR(30),
    ADD COLUMN IF NOT EXISTS image_url VARCHAR(500),
    ADD COLUMN IF NOT EXISTS description TEXT,
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT true;

ALTER TABLE engagement.customer_snapshots
    ADD COLUMN IF NOT EXISTS avatar VARCHAR(500),
    ADD COLUMN IF NOT EXISTS points INT NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS engagement.reviews (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL,
    customer_id BIGINT,
    order_id BIGINT,
    user_name VARCHAR(150),
    user_avatar VARCHAR(500),
    rating INT NOT NULL CHECK (rating >= 1 AND rating <= 5),
    title VARCHAR(200),
    content TEXT NOT NULL,
    is_verified_purchase BOOLEAN NOT NULL DEFAULT false,
    likes_count INT NOT NULL DEFAULT 0,
    status VARCHAR(30) NOT NULL DEFAULT 'APPROVED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_engagement_reviews_product
    ON engagement.reviews (product_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_engagement_reviews_customer
    ON engagement.reviews (customer_id, created_at DESC);

CREATE TABLE IF NOT EXISTS engagement.wishlists (
    id BIGSERIAL PRIMARY KEY,
    customer_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (customer_id, product_id)
);
CREATE INDEX IF NOT EXISTS idx_engagement_wishlists_customer
    ON engagement.wishlists (customer_id, created_at DESC);
