-- V9: Align fixed-width hash columns with JPA varchar mappings after V8.
-- The values remain exactly 64 hexadecimal characters; only the storage type
-- changes so Hibernate's validate mode can verify the schema.

ALTER TABLE orders
    ALTER COLUMN request_hash TYPE VARCHAR(64)
    USING request_hash::VARCHAR;

ALTER TABLE payment_webhook_events
    ALTER COLUMN payload_hash TYPE VARCHAR(64)
    USING payload_hash::VARCHAR;
