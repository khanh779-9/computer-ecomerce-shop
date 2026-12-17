-- V4: one-time transitional backfill from the monolith public schema.
-- Guarded so the migration is a no-op on a dedicated service database.

DO $migration$
BEGIN
    IF to_regclass('public.products') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO engagement.product_snapshots (
                product_id, name, brand, category, sku, price, old_price, rating,
                review_count, sold, stock, art, tint, image_url, description,
                is_active, synced_at
            )
            SELECT p.id, p.name, p.brand, p.category, p.sku, p.price, p.old_price,
                   COALESCE(p.rating, 5.0), p.review_count, p.sold, p.stock,
                   p.art, p.tint, p.image_url, p.description,
                   p.is_active, now()
            FROM public.products p
            ON CONFLICT (product_id) DO UPDATE SET
                name = EXCLUDED.name,
                brand = EXCLUDED.brand,
                category = EXCLUDED.category,
                sku = EXCLUDED.sku,
                price = EXCLUDED.price,
                old_price = EXCLUDED.old_price,
                rating = EXCLUDED.rating,
                review_count = EXCLUDED.review_count,
                sold = EXCLUDED.sold,
                stock = EXCLUDED.stock,
                art = EXCLUDED.art,
                tint = EXCLUDED.tint,
                image_url = EXCLUDED.image_url,
                description = EXCLUDED.description,
                is_active = EXCLUDED.is_active,
                synced_at = EXCLUDED.synced_at
        $sync$;
    END IF;

    IF to_regclass('public.customers') IS NOT NULL THEN
        EXECUTE $sync$
            UPDATE engagement.customer_snapshots c
               SET avatar = sc.avatar,
                   points = COALESCE(sc.points, 0),
                   synced_at = now()
              FROM public.customers sc
             WHERE c.customer_id = sc.id
        $sync$;
    END IF;

    IF to_regclass('public.reviews') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO engagement.reviews (
                id, product_id, customer_id, order_id, user_name, user_avatar,
                rating, title, content, is_verified_purchase, likes_count,
                status, created_at, updated_at
            )
            SELECT r.id, r.product_id, COALESCE(r.customer_id, r.user_id), r.order_id,
                   r.user_name, r.user_avatar, r.rating, r.title, r.content,
                   r.is_verified_purchase, r.likes_count, r.status,
                   r.created_at, COALESCE(r.updated_at, r.created_at)
            FROM public.reviews r
            ON CONFLICT (id) DO UPDATE SET
                user_name = EXCLUDED.user_name,
                user_avatar = EXCLUDED.user_avatar,
                rating = EXCLUDED.rating,
                title = EXCLUDED.title,
                content = EXCLUDED.content,
                is_verified_purchase = EXCLUDED.is_verified_purchase,
                likes_count = EXCLUDED.likes_count,
                status = EXCLUDED.status,
                updated_at = EXCLUDED.updated_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('engagement.reviews', 'id'),
            COALESCE((SELECT MAX(id) FROM engagement.reviews), 1),
            EXISTS (SELECT 1 FROM engagement.reviews)
        );
    END IF;

    IF to_regclass('public.wishlists') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO engagement.wishlists (id, customer_id, product_id, created_at)
            SELECT w.id, COALESCE(w.customer_id, w.user_id), w.product_id, w.created_at
            FROM public.wishlists w
            ON CONFLICT (id) DO NOTHING
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('engagement.wishlists', 'id'),
            COALESCE((SELECT MAX(id) FROM engagement.wishlists), 1),
            EXISTS (SELECT 1 FROM engagement.wishlists)
        );
    END IF;
END
$migration$;
