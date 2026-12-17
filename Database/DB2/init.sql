-- Consolidated database DB2: Order + Payment + Engagement
-- Local / Docker Compose bootstrap only. Production databases are provisioned
-- by infrastructure. Each service owns its own schema and login role inside
-- this shared database; services never read or write another service's schema
-- at runtime.
--
-- Runs as the PostgreSQL superuser (postgres) against the default database.
-- Docker Compose mounts this file as /docker-entrypoint-initdb.d/02-db2-init.sql.

DO $roles$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'orders_svc') THEN
        CREATE ROLE orders_svc LOGIN PASSWORD 'orders_local_password';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'payment_svc') THEN
        CREATE ROLE payment_svc LOGIN PASSWORD 'payment_local_password';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'engagement_svc') THEN
        CREATE ROLE engagement_svc LOGIN PASSWORD 'engagement_local_password';
    END IF;
END
$roles$;

SELECT 'CREATE DATABASE techzone_db2 OWNER postgres'
 WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'techzone_db2') \gexec

\connect techzone_db2

CREATE SCHEMA IF NOT EXISTS orders AUTHORIZATION orders_svc;
CREATE SCHEMA IF NOT EXISTS payment AUTHORIZATION payment_svc;
CREATE SCHEMA IF NOT EXISTS engagement AUTHORIZATION engagement_svc;

GRANT CONNECT, CREATE ON DATABASE techzone_db2
    TO orders_svc, payment_svc, engagement_svc;

GRANT USAGE, CREATE ON SCHEMA public
    TO orders_svc, payment_svc, engagement_svc;

-- Transitional: the backfill script restores the monolith's legacy public
-- tables into this database before the services start. Service roles may read
-- them only during Flyway's one-time V2/V4 backfill migrations.
GRANT SELECT ON ALL TABLES IN SCHEMA public
    TO orders_svc, payment_svc, engagement_svc;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
    GRANT SELECT ON TABLES TO orders_svc, payment_svc, engagement_svc;

-- Service roles must not be able to touch another service's schema.
REVOKE ALL ON SCHEMA orders FROM payment_svc, engagement_svc;
REVOKE ALL ON SCHEMA payment FROM orders_svc, engagement_svc;
REVOKE ALL ON SCHEMA engagement FROM orders_svc, payment_svc;
GRANT USAGE ON SCHEMA orders TO orders_svc;
GRANT USAGE ON SCHEMA payment TO payment_svc;
GRANT USAGE ON SCHEMA engagement TO engagement_svc;
