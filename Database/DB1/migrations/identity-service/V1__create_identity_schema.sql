-- V1: create the Identity-owned account tables.
-- The service owns this schema. Cross-schema access is only used by the
-- explicitly transitional V2 backfill and operator scripts.

CREATE SCHEMA IF NOT EXISTS identity;

CREATE TABLE IF NOT EXISTS identity.internal_users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255),
    full_name VARCHAR(150),
    phone VARCHAR(20),
    membership_tier VARCHAR(30) NOT NULL DEFAULT 'Bạc',
    points INT NOT NULL DEFAULT 0,
    avatar VARCHAR(500),
    role VARCHAR(30) NOT NULL DEFAULT 'ADMIN',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    last_login_at TIMESTAMPTZ,
    permissions JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_identity_internal_users_role
    ON identity.internal_users(role);
CREATE INDEX IF NOT EXISTS idx_identity_internal_users_status
    ON identity.internal_users(status);

CREATE TABLE IF NOT EXISTS identity.customers (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255),
    full_name VARCHAR(150),
    phone VARCHAR(20),
    membership_tier VARCHAR(30) NOT NULL DEFAULT 'Bạc',
    points INT NOT NULL DEFAULT 0,
    avatar VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_identity_customers_points_nonnegative CHECK (points >= 0)
);
