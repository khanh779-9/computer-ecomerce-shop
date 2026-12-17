-- V2: one-time transitional backfill from the monolith public schema.
-- IDs are preserved so order and payment references keep their meaning after
-- a future cutover. This script is not part of the service runtime.

DO $migration$
BEGIN
    IF to_regclass('public.products') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO commerce.product_snapshots (
                product_id, sku, name, brand, category, price, old_price,
                art, tint, stock, is_active, synced_at
            )
            SELECT
                p.id, p.sku, p.name, p.brand, p.category, p.price, p.old_price,
                p.art, p.tint, p.stock, COALESCE(p.is_active, true), now()
            FROM public.products p
            ON CONFLICT (product_id) DO UPDATE SET
                sku = EXCLUDED.sku,
                name = EXCLUDED.name,
                brand = EXCLUDED.brand,
                category = EXCLUDED.category,
                price = EXCLUDED.price,
                old_price = EXCLUDED.old_price,
                art = EXCLUDED.art,
                tint = EXCLUDED.tint,
                stock = EXCLUDED.stock,
                is_active = EXCLUDED.is_active,
                synced_at = EXCLUDED.synced_at
        $sync$;
    ELSE
        RAISE NOTICE 'public.products is not available; product_snapshots starts empty';
    END IF;

    IF to_regclass('public.vouchers') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO commerce.vouchers (
                id, code, description, discount_amount, discount_percent,
                min_order_amount, is_free_ship, is_active, starts_at, expires_at,
                max_usage, max_usage_per_customer, used_count, created_at
            )
            SELECT
                v.id, v.code, v.description, v.discount_amount, v.discount_percent,
                v.min_order_amount, v.is_free_ship, v.is_active, v.starts_at, v.expires_at,
                v.max_usage, v.max_usage_per_customer, v.used_count, v.created_at
            FROM public.vouchers v
            ON CONFLICT (id) DO UPDATE SET
                code = EXCLUDED.code,
                description = EXCLUDED.description,
                discount_amount = EXCLUDED.discount_amount,
                discount_percent = EXCLUDED.discount_percent,
                min_order_amount = EXCLUDED.min_order_amount,
                is_free_ship = EXCLUDED.is_free_ship,
                is_active = EXCLUDED.is_active,
                starts_at = EXCLUDED.starts_at,
                expires_at = EXCLUDED.expires_at,
                max_usage = EXCLUDED.max_usage,
                max_usage_per_customer = EXCLUDED.max_usage_per_customer,
                used_count = EXCLUDED.used_count
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('commerce.vouchers', 'id'),
            COALESCE((SELECT MAX(id) FROM commerce.vouchers), 1),
            EXISTS (SELECT 1 FROM commerce.vouchers)
        );
    END IF;

    IF to_regclass('public.voucher_redemptions') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO commerce.voucher_redemptions (
                id, voucher_id, order_id, customer_id, voucher_code,
                discount_amount, status, reserved_at, used_at, released_at
            )
            SELECT
                r.id, r.voucher_id, r.order_id, r.customer_id, r.voucher_code,
                r.discount_amount, r.status, r.reserved_at, r.used_at, r.released_at
            FROM public.voucher_redemptions r
            JOIN commerce.vouchers v ON v.id = r.voucher_id
            ON CONFLICT (order_id) DO UPDATE SET
                voucher_id = EXCLUDED.voucher_id,
                customer_id = EXCLUDED.customer_id,
                voucher_code = EXCLUDED.voucher_code,
                discount_amount = EXCLUDED.discount_amount,
                status = EXCLUDED.status,
                reserved_at = EXCLUDED.reserved_at,
                used_at = EXCLUDED.used_at,
                released_at = EXCLUDED.released_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('commerce.voucher_redemptions', 'id'),
            COALESCE((SELECT MAX(id) FROM commerce.voucher_redemptions), 1),
            EXISTS (SELECT 1 FROM commerce.voucher_redemptions)
        );
    END IF;

    IF to_regclass('public.carts') IS NOT NULL THEN
        EXECUTE $sync$
            WITH ranked AS (
                SELECT id, customer_id, created_at, updated_at,
                       FIRST_VALUE(id) OVER (PARTITION BY customer_id ORDER BY id) AS keeper_id
                FROM public.carts
                WHERE customer_id IS NOT NULL
            )
            INSERT INTO commerce.carts (id, customer_id, session_id, created_at, updated_at)
            SELECT r.id, r.customer_id, NULL, r.created_at, r.updated_at
            FROM ranked r
            WHERE r.id = r.keeper_id
            ON CONFLICT (id) DO NOTHING
        $sync$;

        EXECUTE $sync$
            WITH ranked AS (
                SELECT id, session_id, created_at, updated_at,
                       FIRST_VALUE(id) OVER (PARTITION BY session_id ORDER BY id) AS keeper_id
                FROM public.carts
                WHERE customer_id IS NULL
                  AND session_id IS NOT NULL
                  AND btrim(session_id) <> ''
            )
            INSERT INTO commerce.carts (id, customer_id, session_id, created_at, updated_at)
            SELECT r.id, NULL, r.session_id, r.created_at, r.updated_at
            FROM ranked r
            WHERE r.id = r.keeper_id
            ON CONFLICT (id) DO NOTHING
        $sync$;

        EXECUTE $sync$
            WITH customer_rank AS (
                SELECT id,
                       FIRST_VALUE(id) OVER (PARTITION BY customer_id ORDER BY id) AS keeper_id
                FROM public.carts
                WHERE customer_id IS NOT NULL
            ), guest_rank AS (
                SELECT id,
                       FIRST_VALUE(id) OVER (PARTITION BY session_id ORDER BY id) AS keeper_id
                FROM public.carts
                WHERE customer_id IS NULL
                  AND session_id IS NOT NULL
                  AND btrim(session_id) <> ''
            ), mapping AS (
                SELECT id AS old_id, keeper_id AS new_id FROM customer_rank
                UNION ALL
                SELECT id AS old_id, keeper_id AS new_id FROM guest_rank
            )
            INSERT INTO commerce.cart_items (cart_id, product_id, quantity)
            SELECT m.new_id, ci.product_id, SUM(ci.quantity)
            FROM public.carts c
            JOIN mapping m ON m.old_id = c.id
            JOIN public.cart_items ci ON ci.cart_id = c.id
            GROUP BY m.new_id, ci.product_id
            ON CONFLICT (cart_id, product_id)
            DO UPDATE SET quantity = EXCLUDED.quantity
        $sync$;

        PERFORM setval(
            pg_get_serial_sequence('commerce.carts', 'id'),
            COALESCE((SELECT MAX(id) FROM commerce.carts), 1),
            EXISTS (SELECT 1 FROM commerce.carts)
        );
        PERFORM setval(
            pg_get_serial_sequence('commerce.cart_items', 'id'),
            COALESCE((SELECT MAX(id) FROM commerce.cart_items), 1),
            EXISTS (SELECT 1 FROM commerce.cart_items)
        );
    END IF;
END
$migration$;
