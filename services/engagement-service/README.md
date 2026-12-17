# TechZone Engagement Service

Vertical slice cho **Warranty + Notification** (Milestone 4). Service sở hữu schema PostgreSQL `engagement` riêng và cung cấp contract versioned cho bảo hành, RMA, sự kiện sửa chữa và thông báo khách hàng.

> Trạng thái: **candidate đã dựng, chưa cutover traffic người dùng**. Frontend vẫn gọi `/api/warranty/**` của monolith.

## Clean Architecture

```text
interfaces       REST controller, DTO, correlation ID, error mapping
    ↓
application     WarrantyService, NotificationService; không phụ thuộc Spring
    ↓
domain          model + repository interfaces + TransactionRunner
    ↑
infrastructure  JDBC adapter, snapshot adapter, security, cấu hình, Flyway
```

`EngagementArchitectureTest` dùng ArchUnit để chặn dependency sai chiều.

## API versioned

- `GET /api/engagement/v1/warranty/lookup?q=` — public, tra cứu theo serial / SĐT / mã RMA.
- `GET /api/engagement/v1/warranty/my-warranties` — JWT customer.
- `POST /api/engagement/v1/warranty/claims` — JWT customer; kiểm tra ownership, hạn bảo hành, claim đang mở; sinh mã RMA và bước sửa chữa đầu tiên.
- `GET /api/engagement/v1/warranty/admin/warranties` — ADMIN.
- `POST /api/engagement/v1/warranty/admin/serials` — ADMIN, đăng ký serial và kích hoạt bảo hành (mặc định 12 tháng).
- `PATCH /api/engagement/v1/warranty/admin/claims/{id}/status` — ADMIN.
- `POST /api/engagement/v1/warranty/admin/claims/{id}/events` — ADMIN, thêm bước timeline.
- `GET /api/engagement/v1/notifications?unreadOnly=`, `PATCH /{id}/read`, `POST /read-all` — JWT customer (chỉ thấy thông báo của mình).
- `GET /api/engagement/v1/notifications/admin?limit=` — ADMIN.
- `GET /actuator/health/readiness`

## Dữ liệu

- `engagement.product_snapshots`, `engagement.customer_snapshots`: bản chụp product/customer facts, backfill một lần từ `public.products` / `public.customers`.
- `engagement.product_serials`, `engagement.warranties`: serial duy nhất + bảo hành 1-1; trạng thái hiệu lực `EXPIRED` suy ra từ `expires_at`.
- `engagement.warranty_claims`, `engagement.warranty_repair_events`: RMA unique, timeline theo `step_order`.
- `engagement.notifications`: inbox theo khách hàng, đánh dấu đã đọc idempotent.
- Flyway history riêng: `engagement.engagement_flyway_schema_history`, `V1` tạo schema, `V2` backfill một lần giữ nguyên ID.

## Chạy local

```powershell
cd services/engagement-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_computer'
$env:DB_USERNAME='postgres'
$env:DB_PASSWORD='123'
$env:JWT_SECRET='<same-secret-as-monolith-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:SERVER_PORT='8086'
mvn.cmd spring-boot:run
```

## Cutover gates còn lại

1. Đồng bộ `product_snapshots` / `customer_snapshots` liên tục từ Catalog và Identity.
2. Sự kiện tạo thông báo (đơn hàng, bảo hành) phát qua outbox thay vì ghi chung DB.
3. Contract parity test với monolith và rollback rehearsal.
