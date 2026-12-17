# TechZone Order Service

Vertical slice cho **Order** (Milestone 4). Service sở hữu schema PostgreSQL `orders` riêng và cung cấp contract versioned cho checkout và vòng đời đơn hàng.

> Trạng thái: **candidate đã dựng, chưa cutover traffic người dùng**. Frontend vẫn gọi `/api/orders/**` của monolith.

## Clean Architecture

```text
interfaces       HTTP controller, DTO, OrderAccessToken, correlation ID, error mapping
    ↓
application     OrderService, OrderExpirationProcessor, OrderTotals; không phụ thuộc Spring
    ↓
domain          model + repository/port (OrderRepository, InventoryRepository,
                VoucherReservationPort, OrderAccessTokenIssuer, OutboxRepository)
    ↑
infrastructure  JDBC adapter, HTTP client sang Commerce, HMAC token, scheduler, security
```

`OrderArchitectureTest` dùng ArchUnit để chặn dependency sai chiều.

## API versioned

- `POST /api/orders/v1/orders` — checkout public (khách hoặc JWT customer). Bắt buộc header `Idempotency-Key` (16–128 ký tự an toàn). Khách nhận cookie `TZ_CART_SESSION` HttpOnly và `accessToken` HMAC để xem đơn.
- `GET /api/orders/v1/orders/my-orders` — JWT customer.
- `GET /api/orders/v1/orders/{id}` — ADMIN, chủ đơn (JWT customer), hoặc khách có `X-Order-Access-Token` / `accessToken` query.
- `GET /api/orders/v1/orders` — ADMIN, phân trang.
- `PATCH /api/orders/v1/orders/{id}/status` — ADMIN, kiểm tra state machine.
- `DELETE /api/orders/v1/orders/{id}` — ADMIN, chỉ đơn `CANCELLED`.
- `GET /actuator/health/readiness`

## Tích hợp service-to-service

- **Voucher**: gọi Commerce qua `COMMERCE_BASE_URL` + header `X-Internal-Token`:
  `POST /api/commerce/v1/internal/redemptions/reserve`, `/{orderId}/used`, `/{orderId}/release`.
- **Inventory**: trừ/hoàn tồn kho trên snapshot cục bộ `orders.inventory_snapshots` trong cùng transaction (khoá theo thứ tự product id tăng dần). Đồng bộ liên tục từ Catalog là gate trước cutover.

## Dữ liệu

- `orders.orders`, `orders.order_items`: giữ nguyên cột và ràng buộc như monolith; `stock_compensation_status` idempotent khi hoàn kho.
- `orders.inventory_snapshots`: bản chụp product facts, backfill một lần từ `public.products`.
- `orders.outbox_events`: sự kiện `payment.expired` ghi cùng transaction khi huỷ đơn quá hạn.
- Flyway history riêng: `orders.orders_flyway_schema_history`.

## Chạy local

```powershell
cd services/order-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_computer'
$env:DB_USERNAME='postgres'
$env:DB_PASSWORD='123'
$env:JWT_SECRET='<same-secret-as-monolith-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:INTERNAL_API_KEY='local-internal-key'
$env:COMMERCE_BASE_URL='http://localhost:8083'
$env:SERVER_PORT='8084'
mvn.cmd spring-boot:run
```

## Cutover gates còn lại

1. Đồng bộ `inventory_snapshots` liên tục từ Catalog.
2. Payment callback/IPN cập nhật trạng thái đơn qua Order API thay vì monolith.
3. Contract parity test với monolith và rollback rehearsal.
