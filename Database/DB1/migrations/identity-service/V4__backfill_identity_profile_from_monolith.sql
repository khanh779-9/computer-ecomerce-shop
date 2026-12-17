-- V4: one-time transitional backfill for address book and settings.
-- The guards keep this migration a no-op when the service owns a separate
-- database that does not contain the monolith public schema.

DO $migration$
BEGIN
    IF to_regclass('public.customer_addresses') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO identity.customer_addresses (
                id, customer_id, label, recipient_name, phone, address_line,
                province, district, ward, is_default, created_at, updated_at
            )
            SELECT a.id, a.customer_id, a.label, a.recipient_name, a.phone,
                   a.address_line, a.province, a.district, a.ward, a.is_default,
                   a.created_at, a.updated_at
            FROM public.customer_addresses a
            JOIN identity.customers c ON c.id = a.customer_id
            ON CONFLICT (id) DO UPDATE SET
                label = EXCLUDED.label,
                recipient_name = EXCLUDED.recipient_name,
                phone = EXCLUDED.phone,
                address_line = EXCLUDED.address_line,
                province = EXCLUDED.province,
                district = EXCLUDED.district,
                ward = EXCLUDED.ward,
                is_default = EXCLUDED.is_default,
                updated_at = EXCLUDED.updated_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('identity.customer_addresses', 'id'),
            COALESCE((SELECT MAX(id) FROM identity.customer_addresses), 1),
            EXISTS (SELECT 1 FROM identity.customer_addresses)
        );
    END IF;

    IF to_regclass('public.system_settings') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO identity.system_settings (
                id, setting_key, setting_value, value_type, description,
                is_public, updated_by, created_at, updated_at
            )
            SELECT s.id, s.setting_key, s.setting_value, s.value_type,
                   s.description, s.is_public, s.updated_by, s.created_at,
                   s.updated_at
            FROM public.system_settings s
            ON CONFLICT (setting_key) DO UPDATE SET
                setting_value = EXCLUDED.setting_value,
                value_type = EXCLUDED.value_type,
                description = EXCLUDED.description,
                is_public = EXCLUDED.is_public,
                updated_by = EXCLUDED.updated_by,
                updated_at = EXCLUDED.updated_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('identity.system_settings', 'id'),
            COALESCE((SELECT MAX(id) FROM identity.system_settings), 1),
            EXISTS (SELECT 1 FROM identity.system_settings)
        );
    END IF;
END
$migration$;
