-- Transitional operator script for the Catalog strangler step.
-- Run only while public.products remains the write source. The service itself
-- never executes this SQL at runtime.

BEGIN;

SELECT pg_advisory_xact_lock(hashtextextended('techzone:catalog-sync:v1', 0));

DO $check$
BEGIN
    IF to_regclass('public.products') IS NULL THEN
        RAISE EXCEPTION 'public.products is required for transitional Catalog sync';
    END IF;
END
$check$;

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
    synced_at = now();

DELETE FROM catalog.products target
WHERE NOT EXISTS (
    SELECT 1
      FROM public.products source
     WHERE source.sku = target.sku
);

COMMIT;
