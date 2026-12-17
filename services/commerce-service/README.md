# TechZone Commerce Service

Vertical slice cho **Promotion + Cart** (Milestone 4). Service sở hữu schema PostgreSQL `commerce` riêng và cung cấp contract versioned cho giỏ hàng và voucher.

> Trạng thái: **candidate đã dựng, chưa cutover traffic người dùng**. Frontend vẫn gọi `/api/cart/**` và `/api/vouchers/**` của monolith.

## Clean Architecture

```text
interfaces       HTTP controller, DTO, cookie guest, error mapping, correlation ID
    ↓
application     CartService, VoucherService; không phụ thuộc Spring
    ↓
domain          model + repository/port + TransactionRunner
    ↑
infrastructure  JDBC adapter, Security, cấu hình, migration
```

`CommerceArchitectureTest` dùng ArchUnit để chặn dependency sai chiều.

## API versioned

- `GET/POST/PUT/DELETE /api/commerce/v1/cart` và `/api/commerce/v1/cart/items/**` — giữ nguyên semantics owner (JWT customer hoặc cookie `TZ_CART_SESSION` HttpOnly), merge guest cart khi đăng nhập.
- `GET /api/commerce/v1/vouchers`, `GET /api/commerce/v1/vouchers/validate` — public.
- `/api/commerce/v1/vouchers/admin/**` — yêu cầu JWT `ADMIN`.
- `POST /api/commerce/v1/internal/redemptions/reserve`, `/{orderId}/used`, `/{orderId}/release` — service-to-service, bảo vệ bằng header `X-Internal-Token` khớp `INTERNAL_API_KEY`.
- `GET /actuator/health/readiness`

## Dữ liệu

- `commerce.carts`, `commerce.cart_items`: ownership `customer_id` hoặc `session_id`, unique partial index như monolith.
- `commerce.vouchers`, `commerce.voucher_redemptions`: reservation `RESERVED → USED/RELEASED`, giới hạn global/per-customer.
- `commerce.product_snapshots`: bản chụp product facts (giá, tồn, active) được backfill một lần từ `public.products`. Sync liên tục bằng event là bước tiếp theo trước cutover.
- Flyway history riêng: `commerce.commerce_flyway_schema_history`, `V1` tạo schema, `V2` backfill một lần giữ nguyên ID.

## Chạy local

```powershell
cd services/commerce-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_computer'
$env:DB_USERNAME='postgres'
$env:DB_PASSWORD='123'
$env:JWT_SECRET='<same-secret-as-monolith-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:INTERNAL_API_KEY='local-internal-key'
$env:SERVER_PORT='8083'
mvn.cmd spring-boot:run
```

## Cutover gates còn lại

1. Đồng bộ `product_snapshots` liên tục từ Catalog/event thay vì backfill một lần.
2. Chuyển frontend/gateway sang `/api/commerce/v1/**`; giữ cookie guest tương thích.
3. Contract parity test với monolith và rollback rehearsal.
