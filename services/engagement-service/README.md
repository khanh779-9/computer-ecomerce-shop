# TechZone Engagement Service

Service **Engagement** đã cutover, sở hữu warranty/RMA, review, wishlist, notification và snapshot product/customer trong schema `engagement` (DB2 `techzone_db2`).

## Clean Architecture

```text
interfaces       REST controller, DTO, correlation ID, error mapping
    ↓
application     WarrantyService, ReviewService, WishlistService, NotificationService; không phụ thuộc Spring
    ↓
domain          model + repository/port + TransactionRunner
    ↑
infrastructure  JDBC adapter, snapshot adapter, HTTP clients, security, migration
```

`EngagementArchitectureTest` dùng ArchUnit để chặn dependency sai chiều.

## API

- Legacy + versioned: `/api/warranty/**` & `/api/engagement/v1/warranty/**` (lookup public, my-warranties, claims, admin warranties/serials/claims/events); `/api/products/{productId}/reviews`, `/summary`, `/api/reviews/**` & `/api/engagement/v1/**`; `/api/wishlist/**`; `/api/notifications/**`.
- Health: `GET /actuator/health/readiness`, metrics `GET /actuator/prometheus`.

## Dữ liệu và tích hợp

- Bảng `engagement.*`: product/customer snapshots, product_serials, warranties, warranty_claims, warranty_repair_events, notifications, reviews, wishlists.
- Consumer `catalog.product.changed` (opt-in) sync product snapshot; gọi Identity (customer/points), Order (purchase verification), Catalog (review stats) qua internal HTTP.
- Flyway history riêng: `engagement.engagement_flyway_schema_history`; `V1` schema, `V2` backfill, `V3` review/wishlist/snapshot fields, `V4` backfill.
- Customer snapshot hiện refresh on-demand; notification producer chưa phát event/outbox.

## Chạy local

```powershell
cd services/engagement-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_db2'
$env:DB_USERNAME='engagement_svc'
$env:DB_PASSWORD='engagement_local_password'
$env:JWT_SECRET='<random-secret-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:INTERNAL_API_KEY='<internal-key>'
$env:IDENTITY_BASE_URL='http://localhost:8082'
$env:ORDER_SERVICE_BASE_URL='http://localhost:8084'
$env:CATALOG_BASE_URL='http://localhost:8081'
$env:SERVER_PORT='8086'
mvn.cmd spring-boot:run
```

Test local: **41/41** pass trên DB2 bằng role `engagement_svc`.
