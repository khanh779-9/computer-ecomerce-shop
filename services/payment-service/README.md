# TechZone Payment Service

Service **Payment** đã cutover, sở hữu ledger, webhook inbox, refund queue, outbox và VNPay create/callback/IPN trong schema `payment` (DB2 `techzone_db2`).

## Clean Architecture

```text
interfaces       REST controller, DTO, correlation ID, error mapping
    ↓
application     VNPayService, PaymentQueryService; không phụ thuộc Spring
    ↓
domain          model + repository/port + domain service
    ↑
infrastructure  JDBC adapter, VNPay signature/url, HTTP Order client, security, migration
```

`PaymentArchitectureTest` dùng ArchUnit để chặn dependency sai chiều.

## API

- Legacy VNPay (frontend/redirect qua Gateway): `POST /api/payment/vnpay/create-payment`, `GET /api/payment/vnpay/create-payment/{orderId}`, `GET /api/payment/vnpay/callback`, `GET /api/payment/vnpay/{ipn,vnpay-ipn}`.
- Versioned: `/api/payment/v1/vnpay/**` và ADMIN ops `/api/payment/v1/{transactions,webhooks,refunds}/**`.
- Health: `GET /actuator/health/readiness`, metrics `GET /actuator/prometheus`.

## Dữ liệu và tích hợp

- `payment.payment_transactions` (ledger), `payment.payment_webhook_events` (inbox dedupe), `payment.payment_transaction_events` (audit), `payment.payment_refund_requests`, `payment.outbox_events`.
- Gọi Order qua `ORDER_SERVICE_BASE_URL` + `X-Internal-Token` (`payment-view`, `payment-capture`), không đọc DB chung.
- Flyway history riêng: `payment.payment_flyway_schema_history`; `V1` schema, `V2` backfill một lần.
- Refund provider adapter chưa tự động gọi VNPay; work item giữ `PENDING` tới khi đối soát. Outbox chưa có relay RabbitMQ.

## Chạy local

```powershell
cd services/payment-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_db2'
$env:DB_USERNAME='payment_svc'
$env:DB_PASSWORD='payment_local_password'
$env:JWT_SECRET='<random-secret-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:INTERNAL_API_KEY='<internal-key>'
$env:ORDER_SERVICE_BASE_URL='http://localhost:8084'
$env:VNPAY_TMN_CODE='<your-tmn-code>'
$env:VNPAY_HASH_SECRET='<your-hash-secret>'
$env:SERVER_PORT='8085'
mvn.cmd spring-boot:run
```

Test local: **13/13** pass trên DB2 bằng role `payment_svc`.
