-- Transitional parity report between monolith write source and Catalog read model.
-- Every result set except the summary counters must be empty before canary.

SELECT
    (SELECT COUNT(*) FROM public.products WHERE is_active = true) AS source_active_count,
    (SELECT COUNT(*) FROM catalog.products WHERE is_active = true) AS catalog_active_count;

SELECT source.sku AS missing_in_catalog
  FROM public.products source
 WHERE source.is_active = true
   AND NOT EXISTS (
       SELECT 1 FROM catalog.products target WHERE target.sku = source.sku
   )
 ORDER BY source.sku;

SELECT target.sku AS extra_in_catalog
  FROM catalog.products target
 WHERE target.is_active = true
   AND NOT EXISTS (
       SELECT 1 FROM public.products source WHERE source.sku = target.sku
   )
 ORDER BY target.sku;

SELECT source.sku AS field_mismatch
  FROM public.products source
  JOIN catalog.products target ON target.sku = source.sku
 WHERE source.name IS DISTINCT FROM target.name
    OR source.brand IS DISTINCT FROM target.brand
    OR source.category IS DISTINCT FROM target.category
    OR source.price IS DISTINCT FROM target.price
    OR source.old_price IS DISTINCT FROM target.old_price
    OR source.rating IS DISTINCT FROM target.rating
    OR source.review_count IS DISTINCT FROM target.review_count
    OR source.sold IS DISTINCT FROM target.sold
    OR source.stock IS DISTINCT FROM target.stock
    OR source.art IS DISTINCT FROM target.art
    OR source.tint IS DISTINCT FROM target.tint
    OR source.image_url IS DISTINCT FROM target.image_url
    OR source.description IS DISTINCT FROM target.description
    OR source.brand_id IS DISTINCT FROM target.brand_id
    OR source.category_id IS DISTINCT FROM target.category_id
    OR source.manufacturer_id IS DISTINCT FROM target.manufacturer_id
    OR source.specifications IS DISTINCT FROM target.specifications
    OR source.warranty_months IS DISTINCT FROM target.warranty_months
    OR source.is_active IS DISTINCT FROM target.is_active
    OR source.published_at IS DISTINCT FROM target.published_at
    OR source.created_at IS DISTINCT FROM target.created_at
    OR source.updated_at IS DISTINCT FROM target.updated_at
 ORDER BY source.sku;
