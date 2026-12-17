# TechZone Payment Service

Vertical slice cho **Payment ledger + refund queue** (Milestone 4). Service sở hữu schema PostgreSQL `payment` riêng và cung cấp các endpoint đọc/ops cho vận hành.

> Trạng thái: **candidate đã dựng, chưa cutover**. Khởi tạo phiên VNPay, callback/IPN và cập nhật đơn vẫn do monolith xử lý (`VNPayServiceImpl` chưa port).

## Clean Architecture

```text
interfaces       REST controller, DTO, correlation ID, error mapping
    ↓
application     PaymentQueryService; không phụ thuộc Spring
    ↓
domain          model + repository interfaces
    ↑
infrastructure  JDBC adapter, security, cấu hình, Flyway
```

`PaymentArchitectureTest` dùng ArchUnit để chặn dependency sai chiều.

## API versioned (ADMIN)

- `GET /api/payment/v1/transactions?status=&page=&size=`
- `GET /api/payment/v1/transactions/{id}`
- `GET /api/payment/v1/transactions/order/{orderId}`
- `GET /api/payment/v1/webhooks?status=&page=&size=`
- `GET /api/payment/v1/webhooks/{id}`
- `GET /api/payment/v1/refunds/pending`
- `GET /api/payment/v1/refunds?status=&page=&size=`
- `GET /api/payment/v1/refunds/{id}`
- `GET /actuator/health/readiness`

## Dữ liệu

- `payment.payment_transactions`: ledger giao dịch, giữ unique provider reference / transaction no / order+idempotency.
- `payment.payment_webhook_events`: inbox dedupe theo `event_key`.
- `payment.payment_transaction_events`: audit append-only chuyển trạng thái.
- `payment.payment_refund_requests`: hàng đợi hoàn tiền `PENDING → SUBMITTED → COMPLETED/FAILED`.
- `payment.outbox_events`: outbox riêng của Payment.
- Flyway history riêng: `payment.payment_flyway_schema_history`, `V1` tạo schema, `V2` backfill một lần giữ nguyên ID.

## Chạy local

```powershell
cd services/payment-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_computer'
$env:DB_USERNAME='postgres'
$env:DB_PASSWORD='123'
$env:JWT_SECRET='<same-secret-as-monolith-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:SERVER_PORT='8085'
mvn.cmd spring-boot:run
```

## Cutover gates còn lại

1. Port `VNPayServiceImpl` (tạo payment URL, callback/IPN idempotent, capture atomic) sang Payment.
2. Payment ghi kết quả về Order qua contract nội bộ thay vì cập nhật DB chung.
3. Refund worker gọi provider và cập nhật `payment_refund_requests`; contract parity + rollback rehearsal.
