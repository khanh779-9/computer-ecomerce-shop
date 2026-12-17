# TechZone Commerce Service

Service **Commerce** đã cutover, sở hữu cart, voucher và product snapshot trong schema `commerce` (DB1 `techzone_db1`).

## Clean Architecture

```text
interfaces       HTTP controller, DTO, cookie guest, error mapping, correlation ID
    ↓
application     CartService, VoucherService; không phụ thuộc Spring
    ↓
domain          model + repository/port + TransactionRunner
    ↑
infrastructure  JDBC adapter, RabbitMQ consumer, security, migration
```

`CommerceArchitectureTest` dùng ArchUnit để chặn dependency sai chiều.

## API

- Legacy + versioned: `/api/cart/**` và `/api/commerce/v1/cart/**`; `/api/vouchers/**` và `/api/commerce/v1/vouchers/**`.
- Voucher admin yêu cầu JWT `ADMIN`; public gồm list/validate voucher.
- Internal (chặn ở Gateway): `POST /api/commerce/v1/internal/redemptions/reserve`, `/{orderId}/used`, `/{orderId}/release` với `X-Internal-Token`.
- Health: `GET /actuator/health/readiness`, metrics `GET /actuator/prometheus`.

## Dữ liệu và events

- `commerce.carts`, `commerce.cart_items`: ownership `customer_id` hoặc `session_id`, unique partial index.
- `commerce.vouchers`, `commerce.voucher_redemptions`: reservation `RESERVED → USED/RELEASED`, giới hạn global/per-customer.
- `commerce.product_snapshots`: snapshot product; consumer RabbitMQ `catalog.product.changed` khi `PRODUCT_SNAPSHOT_CONSUMER_ENABLED=true`.
- Flyway history riêng: `commerce.commerce_flyway_schema_history`, `V1` schema, `V2` backfill một lần.

## Chạy local

```powershell
cd services/commerce-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_db1'
$env:DB_USERNAME='commerce_svc'
$env:DB_PASSWORD='commerce_local_password'
$env:JWT_SECRET='<random-secret-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:INTERNAL_API_KEY='<internal-key>'
$env:SERVER_PORT='8083'
mvn.cmd spring-boot:run
```

Test local: **19/19** pass trên DB1 bằng role `commerce_svc`.
