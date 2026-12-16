-- V2: one-time transitional backfill from the monolith's public.products table.
-- This is deliberately not part of the service runtime. Before cutover, the
-- operator repeats the same operation with scripts/catalog-sync.sql.

DO $migration$
BEGIN
    IF to_regclass('public.products') IS NULL THEN
        RAISE NOTICE 'public.products is not available; Catalog starts empty';
        RETURN;
    END IF;

    EXECUTE $sync$
        INSERT INTO catalog.products (
            id, sku, name, brand, category, brand_id, category_id,
            manufacturer_id, price, old_price, rating, review_count, sold,
            stock, art, tint, image_url, description, created_at, updated_at,
            specifications, warranty_months, is_active, published_at,
            source_updated_at, synced_at
        )
        SELECT
            source.id, source.sku, source.name, source.brand, source.category,
            source.brand_id, source.category_id, source.manufacturer_id,
            source.price, source.old_price, source.rating, source.review_count,
            source.sold, source.stock, source.art, source.tint, source.image_url,
            source.description, source.created_at, source.updated_at,
            source.specifications, source.warranty_months, source.is_active,
            source.published_at, source.updated_at, now()
        FROM public.products source
        ON CONFLICT (sku) DO UPDATE SET
            name = EXCLUDED.name,
            brand = EXCLUDED.brand,
            category = EXCLUDED.category,
            brand_id = EXCLUDED.brand_id,
            category_id = EXCLUDED.category_id,
            manufacturer_id = EXCLUDED.manufacturer_id,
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
            created_at = EXCLUDED.created_at,
            updated_at = EXCLUDED.updated_at,
            specifications = EXCLUDED.specifications,
            warranty_months = EXCLUDED.warranty_months,
            is_active = EXCLUDED.is_active,
            published_at = EXCLUDED.published_at,
            source_updated_at = EXCLUDED.source_updated_at,
            synced_at = now()
    $sync$;

    EXECUTE $cleanup$
        DELETE FROM catalog.products target
        WHERE NOT EXISTS (
            SELECT 1
              FROM public.products source
             WHERE source.sku = target.sku
        )
    $cleanup$;
END
$migration$;
