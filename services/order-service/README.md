# TechZone Order Service

Service **Order** đã cutover, sở hữu checkout, order lifecycle và inventory snapshot trong schema `orders` (DB2 `techzone_db2`).

## Clean Architecture

```text
interfaces       HTTP controller, DTO, order access token, correlation ID, error mapping
    ↓
application     OrderService, OrderExpirationProcessor, OrderTotals; không phụ thuộc Spring
    ↓
domain          model + repository/port (OrderRepository, InventoryRepository,
                VoucherReservationPort, OrderAccessTokenIssuer, OutboxRepository)
    ↑
infrastructure  JDBC adapter, HTTP client Commerce/Catalog, HMAC token, scheduler, security
```

`OrderArchitectureTest` dùng ArchUnit để chặn dependency sai chiều.

## API

- Legacy + versioned: `POST /api/orders` / `POST /api/orders/v1/orders` (bắt buộc `Idempotency-Key`), `GET` list/my-orders, `GET /{id}`, `PATCH /{id}/status`, `DELETE /{id}`.
- Guest checkout nhận cookie `TZ_CART_SESSION` HttpOnly và `accessToken` HMAC (`X-Order-Access-Token`).
- Internal (chặn ở Gateway): `/api/orders/v1/internal/orders/{id}/{payment-view,payment-capture}`, `/api/orders/v1/internal/purchases`, `/api/orders/v1/internal/orders/{orderId}/contains` với `X-Internal-Token`.
- Health: `GET /actuator/health/readiness`, metrics `GET /actuator/prometheus`.

## Tích hợp và dữ liệu

- Voucher gọi Commerce qua `COMMERCE_BASE_URL` + `X-Internal-Token`: `reserve`, `used`, `release`.
- Inventory nằm ở snapshot cục bộ `orders.inventory_snapshots`; consumer `catalog.product.changed` (opt-in) sync snapshot; khóa product theo ID tăng dần.
- `orders.orders`, `orders.order_items`, `orders.outbox_events` (`payment.expired`), Flyway history `orders.orders_flyway_schema_history`.

## Chạy local

```powershell
cd services/order-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_db2'
$env:DB_USERNAME='orders_svc'
$env:DB_PASSWORD='orders_local_password'
$env:JWT_SECRET='<random-secret-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:INTERNAL_API_KEY='<internal-key>'
$env:COMMERCE_BASE_URL='http://localhost:8083'
$env:CATALOG_BASE_URL='http://localhost:8081'
$env:SERVER_PORT='8084'
mvn.cmd spring-boot:run
```

Test local: **19/19** pass trên DB2 bằng role `orders_svc`. Outbox `payment.expired` mới ghi bảng, chưa có relay RabbitMQ.
