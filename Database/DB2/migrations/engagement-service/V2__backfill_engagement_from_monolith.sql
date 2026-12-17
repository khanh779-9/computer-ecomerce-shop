-- V2: one-time transitional backfill from the monolith public schema.
-- IDs are preserved so support tooling and RMA references keep their meaning.

DO $migration$
BEGIN
    IF to_regclass('public.products') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO engagement.product_snapshots (product_id, name, brand, category, synced_at)
            SELECT p.id, p.name, p.brand, p.category, now()
            FROM public.products p
            ON CONFLICT (product_id) DO UPDATE SET
                name = EXCLUDED.name,
                brand = EXCLUDED.brand,
                category = EXCLUDED.category,
                synced_at = EXCLUDED.synced_at
        $sync$;
    END IF;

    IF to_regclass('public.customers') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO engagement.customer_snapshots (customer_id, full_name, email, phone, synced_at)
            SELECT c.id, COALESCE(c.full_name, ''), c.email, c.phone, now()
            FROM public.customers c
            ON CONFLICT (customer_id) DO UPDATE SET
                full_name = EXCLUDED.full_name,
                email = EXCLUDED.email,
                phone = EXCLUDED.phone,
                synced_at = EXCLUDED.synced_at
        $sync$;
    END IF;

    IF to_regclass('public.product_serials') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO engagement.product_serials (
                id, product_id, serial_number, order_id, customer_id, sold_at, created_at
            )
            SELECT s.id, s.product_id, s.serial_number, s.order_id, s.customer_id,
                   s.sold_at, s.created_at
            FROM public.product_serials s
            JOIN engagement.product_snapshots p ON p.product_id = s.product_id
            ON CONFLICT (serial_number) DO UPDATE SET
                product_id = EXCLUDED.product_id,
                order_id = EXCLUDED.order_id,
                customer_id = EXCLUDED.customer_id,
                sold_at = EXCLUDED.sold_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('engagement.product_serials', 'id'),
            COALESCE((SELECT MAX(id) FROM engagement.product_serials), 1),
            EXISTS (SELECT 1 FROM engagement.product_serials)
        );
    END IF;

    IF to_regclass('public.warranties') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO engagement.warranties (
                id, serial_id, warranty_months, starts_at, expires_at, status,
                created_at, updated_at
            )
            SELECT w.id, w.serial_id, w.warranty_months, w.starts_at, w.expires_at,
                   w.status, w.created_at, COALESCE(w.updated_at, w.created_at)
            FROM public.warranties w
            JOIN engagement.product_serials s ON s.id = w.serial_id
            ON CONFLICT (id) DO UPDATE SET
                warranty_months = EXCLUDED.warranty_months,
                starts_at = EXCLUDED.starts_at,
                expires_at = EXCLUDED.expires_at,
                status = EXCLUDED.status,
                updated_at = EXCLUDED.updated_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('engagement.warranties', 'id'),
            COALESCE((SELECT MAX(id) FROM engagement.warranties), 1),
            EXISTS (SELECT 1 FROM engagement.warranties)
        );
    END IF;

    IF to_regclass('public.warranty_claims') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO engagement.warranty_claims (
                id, warranty_id, rma_code, issue, status, received_at, resolved_at
            )
            SELECT c.id, c.warranty_id, c.rma_code, c.issue, c.status,
                   c.received_at, c.resolved_at
            FROM public.warranty_claims c
            JOIN engagement.warranties w ON w.id = c.warranty_id
            ON CONFLICT (id) DO UPDATE SET
                status = EXCLUDED.status,
                issue = EXCLUDED.issue,
                resolved_at = EXCLUDED.resolved_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('engagement.warranty_claims', 'id'),
            COALESCE((SELECT MAX(id) FROM engagement.warranty_claims), 1),
            EXISTS (SELECT 1 FROM engagement.warranty_claims)
        );
    END IF;

    IF to_regclass('public.warranty_repair_events') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO engagement.warranty_repair_events (
                id, claim_id, step_order, title, description, event_at, completed
            )
            SELECT e.id, e.claim_id, e.step_order, e.title, e.description,
                   e.event_at, e.completed
            FROM public.warranty_repair_events e
            JOIN engagement.warranty_claims c ON c.id = e.claim_id
            ON CONFLICT (id) DO UPDATE SET
                title = EXCLUDED.title,
                description = EXCLUDED.description,
                event_at = EXCLUDED.event_at,
                completed = EXCLUDED.completed
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('engagement.warranty_repair_events', 'id'),
            COALESCE((SELECT MAX(id) FROM engagement.warranty_repair_events), 1),
            EXISTS (SELECT 1 FROM engagement.warranty_repair_events)
        );
    END IF;

    IF to_regclass('public.notifications') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO engagement.notifications (
                id, audience, customer_id, user_id, type, title, message,
                action_url, is_read, created_at, read_at
            )
            SELECT n.id, n.audience, n.customer_id, n.user_id, n.type, n.title,
                   n.message, n.action_url, n.is_read, n.created_at, n.read_at
            FROM public.notifications n
            ON CONFLICT (id) DO UPDATE SET
                is_read = EXCLUDED.is_read,
                read_at = EXCLUDED.read_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('engagement.notifications', 'id'),
            COALESCE((SELECT MAX(id) FROM engagement.notifications), 1),
            EXISTS (SELECT 1 FROM engagement.notifications)
        );
    END IF;
END
$migration$;
