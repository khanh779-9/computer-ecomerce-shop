-- Consolidated database DB1: Identity + Catalog + Commerce
-- Local / Docker Compose bootstrap only. Production databases are provisioned
-- by infrastructure. Each service owns its own schema and login role inside
-- this shared database; services never read or write another service's schema
-- at runtime.
--
-- Runs as the PostgreSQL superuser (postgres) against the default database.
-- Docker Compose mounts this file as /docker-entrypoint-initdb.d/01-db1-init.sql.

DO $roles$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'identity_svc') THEN
        CREATE ROLE identity_svc LOGIN PASSWORD 'identity_local_password';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'catalog_svc') THEN
        CREATE ROLE catalog_svc LOGIN PASSWORD 'catalog_local_password';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'commerce_svc') THEN
        CREATE ROLE commerce_svc LOGIN PASSWORD 'commerce_local_password';
    END IF;
END
$roles$;

SELECT 'CREATE DATABASE techzone_db1 OWNER postgres'
 WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'techzone_db1') \gexec

\connect techzone_db1

CREATE SCHEMA IF NOT EXISTS identity AUTHORIZATION identity_svc;
CREATE SCHEMA IF NOT EXISTS catalog AUTHORIZATION catalog_svc;
CREATE SCHEMA IF NOT EXISTS commerce AUTHORIZATION commerce_svc;

GRANT CONNECT, CREATE ON DATABASE techzone_db1
    TO identity_svc, catalog_svc, commerce_svc;

GRANT USAGE, CREATE ON SCHEMA public
    TO identity_svc, catalog_svc, commerce_svc;

-- Transitional: the backfill script restores the monolith's legacy public
-- tables into this database before the services start. Service roles may read
-- them only during Flyway's one-time V2/V4 backfill migrations.
GRANT SELECT ON ALL TABLES IN SCHEMA public
    TO identity_svc, catalog_svc, commerce_svc;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
    GRANT SELECT ON TABLES TO identity_svc, catalog_svc, commerce_svc;

-- Service roles must not be able to touch another service's schema.
REVOKE ALL ON SCHEMA identity FROM catalog_svc, commerce_svc;
REVOKE ALL ON SCHEMA catalog FROM identity_svc, commerce_svc;
REVOKE ALL ON SCHEMA commerce FROM identity_svc, catalog_svc;
GRANT USAGE ON SCHEMA identity TO identity_svc;
GRANT USAGE ON SCHEMA catalog TO catalog_svc;
GRANT USAGE ON SCHEMA commerce TO commerce_svc;
