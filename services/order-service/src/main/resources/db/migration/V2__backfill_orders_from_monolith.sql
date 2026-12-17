-- V2: one-time transitional backfill from the monolith public schema.
-- IDs are preserved so payment and warranty references keep their meaning.

DO $migration$
BEGIN
    IF to_regclass('public.products') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO orders.inventory_snapshots (product_id, name, price, stock, is_active, synced_at)
            SELECT p.id, p.name, p.price, p.stock, COALESCE(p.is_active, true), now()
            FROM public.products p
            ON CONFLICT (product_id) DO UPDATE SET
                name = EXCLUDED.name,
                price = EXCLUDED.price,
                stock = EXCLUDED.stock,
                is_active = EXCLUDED.is_active,
                synced_at = EXCLUDED.synced_at
        $sync$;
    END IF;

    IF to_regclass('public.orders') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO orders.orders (
                id, customer_id, status, payment_method, recipient_name, phone, address, note,
                voucher_code, discount_amount, subtotal, shipping_fee, total,
                idempotency_key, idempotency_owner, request_hash, stock_restored_at,
                payment_deadline_at, deleted_at, version, captured_payment_transaction_id,
                created_at, updated_at
            )
            SELECT
                o.id, o.customer_id, o.status, o.payment_method, o.recipient_name, o.phone,
                o.address, o.note, o.voucher_code, o.discount_amount, o.subtotal,
                o.shipping_fee, o.total, o.idempotency_key,
                COALESCE(o.idempotency_owner,
                    CASE WHEN o.customer_id IS NOT NULL
                         THEN 'customer:' || o.customer_id::TEXT
                         ELSE 'legacy-guest:' || o.id::TEXT END),
                o.request_hash, o.stock_restored_at, o.payment_deadline_at, o.deleted_at,
                COALESCE(o.version, 0), o.captured_payment_transaction_id,
                o.created_at, COALESCE(o.updated_at, o.created_at)
            FROM public.orders o
            ON CONFLICT (id) DO UPDATE SET
                status = EXCLUDED.status,
                payment_method = EXCLUDED.payment_method,
                recipient_name = EXCLUDED.recipient_name,
                phone = EXCLUDED.phone,
                address = EXCLUDED.address,
                note = EXCLUDED.note,
                voucher_code = EXCLUDED.voucher_code,
                discount_amount = EXCLUDED.discount_amount,
                subtotal = EXCLUDED.subtotal,
                shipping_fee = EXCLUDED.shipping_fee,
                total = EXCLUDED.total,
                stock_restored_at = EXCLUDED.stock_restored_at,
                payment_deadline_at = EXCLUDED.payment_deadline_at,
                deleted_at = EXCLUDED.deleted_at,
                updated_at = EXCLUDED.updated_at
        $sync$;

        PERFORM setval(
            pg_get_serial_sequence('orders.orders', 'id'),
            COALESCE((SELECT MAX(id) FROM orders.orders), 1),
            EXISTS (SELECT 1 FROM orders.orders)
        );
    END IF;

    IF to_regclass('public.order_items') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO orders.order_items (
                id, order_id, product_id, product_name, unit_price, quantity,
                stock_compensation_status, stock_compensation_error, stock_restored_at
            )
            SELECT
                i.id, i.order_id, i.product_id, i.product_name, i.unit_price, i.quantity,
                i.stock_compensation_status, i.stock_compensation_error, i.stock_restored_at
            FROM public.order_items i
            JOIN orders.orders o ON o.id = i.order_id
            ON CONFLICT (id) DO UPDATE SET
                stock_compensation_status = EXCLUDED.stock_compensation_status,
                stock_compensation_error = EXCLUDED.stock_compensation_error,
                stock_restored_at = EXCLUDED.stock_restored_at
        $sync$;

        PERFORM setval(
            pg_get_serial_sequence('orders.order_items', 'id'),
            COALESCE((SELECT MAX(id) FROM orders.order_items), 1),
            EXISTS (SELECT 1 FROM orders.order_items)
        );
    END IF;
END
$migration$;
