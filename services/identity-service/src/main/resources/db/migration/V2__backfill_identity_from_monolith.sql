-- V2: one-time transitional backfill from the monolith public.users and
-- public.customers tables. IDs are preserved so existing tokens keep working
-- after a future cutover. This is not part of the service runtime.

DO $migration$
BEGIN
    IF to_regclass('public.users') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO identity.internal_users (
                id, email, password_hash, full_name, phone, membership_tier,
                points, avatar, role, status, last_login_at, created_at, updated_at
            )
            SELECT
                source.id, source.email, source.password_hash, source.full_name,
                source.phone, source.membership_tier, source.points,
                source.avatar, source.role, source.status, source.last_login_at,
                source.created_at, source.updated_at
            FROM public.users source
            ON CONFLICT (id) DO UPDATE SET
                email = EXCLUDED.email,
                password_hash = EXCLUDED.password_hash,
                full_name = EXCLUDED.full_name,
                phone = EXCLUDED.phone,
                membership_tier = EXCLUDED.membership_tier,
                points = EXCLUDED.points,
                avatar = EXCLUDED.avatar,
                role = EXCLUDED.role,
                status = EXCLUDED.status,
                last_login_at = EXCLUDED.last_login_at,
                updated_at = EXCLUDED.updated_at
        $sync$;

        PERFORM setval(
            pg_get_serial_sequence('identity.internal_users', 'id'),
            COALESCE((SELECT MAX(id) FROM identity.internal_users), 1),
            EXISTS (SELECT 1 FROM identity.internal_users)
        );
    ELSE
        RAISE NOTICE 'public.users is not available; internal_users starts empty';
    END IF;

    IF to_regclass('public.customers') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO identity.customers (
                id, email, password_hash, full_name, phone, membership_tier,
                points, avatar, created_at, updated_at
            )
            SELECT
                source.id, source.email, source.password_hash, source.full_name,
                source.phone, source.membership_tier, source.points,
                source.avatar, source.created_at, source.updated_at
            FROM public.customers source
            ON CONFLICT (id) DO UPDATE SET
                email = EXCLUDED.email,
                password_hash = EXCLUDED.password_hash,
                full_name = EXCLUDED.full_name,
                phone = EXCLUDED.phone,
                membership_tier = EXCLUDED.membership_tier,
                points = EXCLUDED.points,
                avatar = EXCLUDED.avatar,
                updated_at = EXCLUDED.updated_at
        $sync$;

        PERFORM setval(
            pg_get_serial_sequence('identity.customers', 'id'),
            COALESCE((SELECT MAX(id) FROM identity.customers), 1),
            EXISTS (SELECT 1 FROM identity.customers)
        );
    ELSE
        RAISE NOTICE 'public.customers is not available; customers starts empty';
    END IF;
END
$migration$;
