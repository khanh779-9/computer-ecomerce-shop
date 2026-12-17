-- V2: one-time transitional backfill from the monolith public schema.
-- IDs are preserved so order.captured_payment_transaction_id keeps its meaning.

DO $migration$
BEGIN
    IF to_regclass('public.payment_transactions') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO payment.payment_transactions (
                id, order_id, provider, idempotency_key, request_hash, payment_url,
                provider_reference, provider_transaction_no, amount, currency, status,
                bank_code, expires_at, completed_at, provider_paid_at, created_at, updated_at
            )
            SELECT
                t.id, t.order_id, t.provider, t.idempotency_key, t.request_hash, t.payment_url,
                t.provider_reference, t.provider_transaction_no, t.amount, t.currency, t.status,
                t.bank_code, t.expires_at, t.completed_at, t.provider_paid_at,
                t.created_at, COALESCE(t.updated_at, t.created_at)
            FROM public.payment_transactions t
            ON CONFLICT (id) DO UPDATE SET
                status = EXCLUDED.status,
                provider_transaction_no = EXCLUDED.provider_transaction_no,
                provider_paid_at = EXCLUDED.provider_paid_at,
                completed_at = EXCLUDED.completed_at,
                updated_at = EXCLUDED.updated_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('payment.payment_transactions', 'id'),
            COALESCE((SELECT MAX(id) FROM payment.payment_transactions), 1),
            EXISTS (SELECT 1 FROM payment.payment_transactions)
        );
    END IF;

    IF to_regclass('public.payment_webhook_events') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO payment.payment_webhook_events (
                id, event_key, provider, provider_reference, provider_transaction_no,
                event_type, payload_hash, payload, status, processing_result,
                error_message, received_at, processed_at
            )
            SELECT
                w.id, w.event_key, w.provider, w.provider_reference, w.provider_transaction_no,
                w.event_type, w.payload_hash, w.payload, w.status, w.processing_result,
                w.error_message, w.received_at, w.processed_at
            FROM public.payment_webhook_events w
            ON CONFLICT (event_key) DO UPDATE SET
                status = EXCLUDED.status,
                processing_result = EXCLUDED.processing_result,
                error_message = EXCLUDED.error_message,
                processed_at = EXCLUDED.processed_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('payment.payment_webhook_events', 'id'),
            COALESCE((SELECT MAX(id) FROM payment.payment_webhook_events), 1),
            EXISTS (SELECT 1 FROM payment.payment_webhook_events)
        );
    END IF;

    IF to_regclass('public.payment_transaction_events') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO payment.payment_transaction_events (
                id, payment_transaction_id, webhook_event_id, event_type,
                from_status, to_status, details, created_at
            )
            SELECT
                e.id, e.payment_transaction_id, e.webhook_event_id, e.event_type,
                e.from_status, e.to_status, e.details, e.created_at
            FROM public.payment_transaction_events e
            JOIN payment.payment_transactions t ON t.id = e.payment_transaction_id
            LEFT JOIN payment.payment_webhook_events w ON w.id = e.webhook_event_id
            WHERE e.webhook_event_id IS NULL OR w.id IS NOT NULL
            ON CONFLICT (id) DO NOTHING
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('payment.payment_transaction_events', 'id'),
            COALESCE((SELECT MAX(id) FROM payment.payment_transaction_events), 1),
            EXISTS (SELECT 1 FROM payment.payment_transaction_events)
        );
    END IF;

    IF to_regclass('public.payment_refund_requests') IS NOT NULL THEN
        EXECUTE $sync$
            INSERT INTO payment.payment_refund_requests (
                id, order_id, payment_transaction_id, provider, provider_reference,
                amount, currency, reason, status, last_error, requested_at, updated_at, completed_at
            )
            SELECT
                r.id, r.order_id, r.payment_transaction_id, r.provider, r.provider_reference,
                r.amount, r.currency, r.reason, r.status, r.last_error,
                r.requested_at, r.updated_at, r.completed_at
            FROM public.payment_refund_requests r
            LEFT JOIN payment.payment_transactions t ON t.id = r.payment_transaction_id
            WHERE r.payment_transaction_id IS NULL OR t.id IS NOT NULL
            ON CONFLICT (id) DO UPDATE SET
                status = EXCLUDED.status,
                last_error = EXCLUDED.last_error,
                updated_at = EXCLUDED.updated_at,
                completed_at = EXCLUDED.completed_at
        $sync$;
        PERFORM setval(
            pg_get_serial_sequence('payment.payment_refund_requests', 'id'),
            COALESCE((SELECT MAX(id) FROM payment.payment_refund_requests), 1),
            EXISTS (SELECT 1 FROM payment.payment_refund_requests)
        );
    END IF;
END
$migration$;
