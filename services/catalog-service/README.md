# TechZone Catalog Service

Vertical slice đầu tiên của chiến lược **Strangler Fig**. Service này chỉ phục vụ **public catalog reads** và sử dụng schema PostgreSQL `catalog`, không đọc bảng của monolith ở runtime.

> Trạng thái: **candidate đã build và parity-check**, chưa cutover traffic người dùng. Frontend vẫn gọi `/api/products`; Gateway trả response từ monolith và chỉ mirror read-only sang Catalog để so sánh.

## Clean Architecture

```text
interfaces       HTTP controller, error mapping, correlation ID
    ↓
application     use cases / orchestration; không phụ thuộc Spring/JPA
    ↓
domain          model + repository port; không phụ thuộc framework
    ↑
infrastructure  JPA adapter, configuration, migration
```

Quy tắc bắt buộc:

- `domain` không import Spring, JPA hoặc HTTP.
- `application` chỉ phụ thuộc port trong `domain`.
- `infrastructure` hiện thực port; controller chỉ gọi use case.
- Không import entity của service khác.
- `CatalogArchitectureTest` dùng ArchUnit để fail build nếu các dependency trên bị vi phạm.

## API versioned

- `GET /api/catalog/v1/products?search=&category=`
- `GET /api/catalog/v1/products/{id}`
- `GET /api/catalog/v1/products/categories`
- `GET /api/catalog/v1/products/bestsellers`
- `GET /api/catalog/v1/products/latest`
- `GET /actuator/health/readiness`

`/api/products/trending-searches` vẫn thuộc monolith vì nó là analytics/Redis concern, không phải product read model.

## Chạy local bằng Java/Maven

```powershell
cd services/catalog-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_computer'
$env:DB_USERNAME='postgres'
$env:DB_PASSWORD='123'
$env:SERVER_PORT='8081'
mvn.cmd spring-boot:run
```

Service đọc `.env` trong thư mục hiện tại hoặc `services/catalog-service/.env` khi chạy từ repository root. Profile `prod` yêu cầu `DB_URL`, `DB_USERNAME` và `DB_PASSWORD`; không có credential DB được hard-code trong cấu hình production.

## Migration và ownership

- Flyway của service dùng history riêng: `catalog.catalog_flyway_schema_history`.
- `V1__create_catalog_read_model.sql` tạo read model và constraint.
- `V2__backfill_catalog_from_monolith.sql` là backfill chuyển tiếp một lần từ `public.products`.
- Runtime chỉ query schema `catalog`; không dùng JPA entity/cross-schema query của monolith.
- Trước shadow/canary, operator chạy lại `scripts/catalog-sync.sql` và `scripts/catalog-reconciliation.sql`.

`catalog-sync.sql` dùng advisory lock và transaction; `catalog-reconciliation.sql` phải trả về:

- source/catalog active count bằng nhau;
- không có SKU missing/extra;
- không có field mismatch.

## Contract parity

Khi monolith và Catalog đều chạy native:

```powershell
$env:MONOLITH_BASE_URL='http://127.0.0.1:18080'
$env:CATALOG_BASE_URL='http://127.0.0.1:18081'
node scripts/catalog-contract-check.mjs
```

Script dùng Node built-ins, không cần package mới, và so sánh status + payload của products, categories, bestsellers, latest và detail. Danh sách product được canonicalize theo `id` để không phụ thuộc thứ tự database.

## Gateway hiện tại

- `GET /api/catalog/**` trỏ tới candidate.
- `GET /api/products`, `/categories`, `/bestsellers`, `/latest` vẫn trả từ monolith.
- Gateway mirror các endpoint collection trên sang Catalog; mirror lỗi không làm hỏng user response.
- Gateway không phụ thuộc health của Catalog để khởi động; candidate down không chặn traffic fallback.
- Chưa có canary percentage và chưa chuyển frontend sang contract mới.

### Live-sync messaging (opt-in)

Catalog nhận sản phẩm qua RabbitMQ thay vì đọc trực tiếp database của monolith. Messaging **mặc định tắt** (`CATALOG_MESSAGING_ENABLED=false`) và chỉ bật khi operator opt-in.

- Backend enqueue event vào outbox (`delivery_scope = EXTERNAL`, event key `catalog-product-{id}-v{version}`) cùng transaction sau khi tăng `catalog_version`.
- Outbox processor publish ra exchange `techzone.events`, chỉ đánh dấu `PUBLISHED` sau publisher confirm + mandatory-return check.
- Catalog consumer parse envelope, kiểm tra payload hash, chốt inbox + projection mutation + audit cùng transaction (advisory lock theo product).
- Event trùng (DUPLICATE) không gây mutation mới. Event ID hoặc source version dùng lại với payload khác bị conflict → inbox `REJECTED`, ghi `event_conflicts`, không ghi đè read model. Envelope-invalid bị reject sang DLQ.
- Bounded retry cho projection failure; sau attempts hết vào DLQ. Đối soát qua `scripts/catalog-reconciliation.sql` và requeue sau khi sửa.

Xem cấu hình đầy đủ trong `services/catalog-service/.env.example` (`CATALOG_MESSAGING_ENABLED`, `RABBITMQ_*`, `CATALOG_EVENTS_*`).

## Cutover gates còn lại

1. Live product sync bằng outbox/inbox; không dual-write không kiểm soát.
2. Reconciliation và contract parity liên tục trên staging.
3. Baseline latency/error/latency shadow và dashboard.
4. Canary 5% → 25% → 50% → 100% với rollback rehearsal.
5. Chỉ chuyển stock write sau khi có inventory reservation protocol.

## Verification local gần nhất (2026-12-16)

- Maven: **31/31 test pass** (unit, HTTP contract, migration, ArchUnit và Catalog live-sync projection).
- Flyway: V1–V3 của Catalog đã áp dụng, JPA validate pass. `V3` bổ sung inbox, projection version, projection audit, semantic conflict audit và rejection audit.
- Data parity: source active **36**, Catalog active **36**, mismatch **0**.
- Clean-database rehearsal: monolith `V1–V14` → Catalog `V1–V3` → backfill/parity **PASS**; database tạm đã được xóa.
- HTTP contract parity: products/categories/bestsellers/latest/detail đều **PASS**.
- Gateway: `nginx -t` pass; Compose config pass.
- CI có job `catalog-live-sync` chạy outbox → RabbitMQ confirm → inbox/projection, bao gồm duplicate idempotency, conflict audit và invalid-envelope DLQ.
