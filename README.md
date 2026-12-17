# TechZone Computer E-Commerce

> Nền tảng thương mại điện tử dành cho máy tính, linh kiện và thiết bị ngoại vi. Hệ thống đã được tách thành **6 microservices độc lập** phía sau **Spring Cloud Gateway**, kèm **Prometheus + Grafana** để giám sát; mã nguồn monolith `Backend/` được giữ lại làm tham chiếu/rollback nhưng không còn chạy trong Compose.

## 1. Trạng thái hiện tại

### Đã hoàn thiện ở tầng reliability

- Java 17 + Spring Boot 4 + Maven; frontend React 18 + TypeScript + Vite.
- **Flyway là nguồn sự thật duy nhất cho schema**: `V1–V13`, `ddl-auto=validate`, không còn seed/migration thủ công lúc startup.
- Cart ownership lấy từ JWT customer hoặc opaque HttpOnly cookie; client không còn tự gửi `userId`/`sessionId`.
- Checkout có `Idempotency-Key`, request hash, PostgreSQL advisory lock và unique index theo customer hoặc guest cart session.
- Order có state machine, soft delete, timeout, compensation tồn kho theo từng item và trạng thái `REFUND_REQUIRED`.
- Product dùng soft-delete; sản phẩm deactivate bị ẩn khỏi catalog/detail/category và checkout từ chối mua, nhưng tồn kho, voucher và dữ liệu tài chính vẫn giữ tham chiếu lịch sử.
- Voucher có reservation theo thời gian thực, giới hạn toàn cục/người dùng và trạng thái `RESERVED → USED/RELEASED`; DELETE chỉ deactivate để giữ audit.
- VNPay có payment transaction ledger, webhook inbox chống xử lý trùng, semantic payload hash, audit trail, outbox và idempotency; amount phải là số nguyên VND hợp lệ và mọi phép nhân/tổng tiền đều có kiểm tra overflow.
- Payment session có `Idempotency-Key`, request hash, advisory lock, unique index và trả lại đúng URL đã tạo khi retry.
- Callback thành công áp dụng capture dưới order row lock; `provider_paid_at` quyết định capture đến trước hay sau deadline.
- Một order giữ một accepted capture; capture thừa tạo refund work item riêng theo payment transaction.
- Payment đã thu không thể bị callback thất bại muộn hạ cấp. Reconciliation định kỳ gắn capture bị bỏ sót và tạo refund work item khi cần.
- Database ép accepted capture và refund work item thuộc đúng order qua composite foreign key; idempotency owner được mở rộng để hỗ trợ legacy key dài.
- Lock ordering được chuẩn hóa: các luồng chạm order sẽ khóa order → payment transaction → refund advisory; checkout khóa product theo ID tăng dần.
- Outbox dùng claim `FOR UPDATE SKIP LOCKED`, fencing token, stale-claim recovery, retry/backoff và idempotent projection. Payment event retry vô hạn; admin requeue event `FAILED` có audit append-only.
- Có `X-Correlation-ID`, Actuator/Prometheus, healthchecks, CI cho service/frontend; client IP chỉ được lấy qua proxy tin cậy.
- **Gateway Service** (`services/gateway-service`, Spring Cloud Gateway WebFlux, :8088): edge duy nhất cho frontend, route legacy + versioned tới 6 service, chặn internal path và API không xác định bằng 404, propagate `X-Correlation-ID`, rate limit theo IP, expose metrics Prometheus.
- **Monitoring** (`monitoring/`): Prometheus scrape 7 service (`/actuator/prometheus`), alert rules `ServiceDown`/`HighHttp5xxRate`/`HighHttpLatencyP95`, Grafana provisioning datasource + dashboard `TechZone Microservices Overview`.
- **Catalog Service** (`services/catalog-service`, DB1 schema `catalog`, :8081): sở hữu toàn bộ product/brand/manufacturer/gallery/trending + outbox; phục vụ cả legacy `/api/products/**`, `/api/brands/**`, `/api/manufacturers/**` và versioned `/api/catalog/v1/**`; ảnh lưu MinIO; Clean Architecture + ArchUnit.
- **Identity Service** (`services/identity-service`, DB1 schema `identity`, :8082): login/register/profile, employee CRUD, địa chỉ, settings; phục vụ legacy `/api/auth/**`, `/api/users/**`, `/api/settings/**` và versioned `/api/identity/v1/**`; internal customer API bảo vệ bằng `X-Internal-Token`; cộng điểm tự cập nhật hạng thành viên; ArchUnit.
- **Commerce Service** (`services/commerce-service`, DB1 schema `commerce`, :8083): cart + voucher `/api/cart/**`, `/api/vouchers/**` và versioned `/api/commerce/v1/**`, internal redemption contract bảo vệ bằng `X-Internal-Token`, consumer RabbitMQ `catalog.product.changed` (opt-in), ArchUnit.
- **Order Service** (`services/order-service`, DB2 schema `orders`, :8084): checkout idempotent, state machine, guest cookie/access token, inventory snapshot + consumer `catalog.product.changed` (opt-in), internal API purchase verification/payment capture, gọi Commerce/Catalog qua HTTP, outbox `payment.expired`, scheduler hết hạn opt-in; phục vụ legacy `/api/orders/**` và versioned `/api/orders/v1/**`.
- **Payment Service** (`services/payment-service`, DB2 schema `payment`, :8085): ledger/webhook/refund/outbox + VNPay `/api/payment/vnpay/{create-payment,callback,ipn}` và versioned `/api/payment/v1/**` (gọi Order qua `ORDER_SERVICE_BASE_URL` + `X-Internal-Token`), read/ops ADMIN.
- **Engagement Service** (`services/engagement-service`, DB2 schema `engagement`, :8086): warranty/RMA, reviews, wishlist, notifications; phục vụ legacy `/api/warranty/**`, `/api/notifications/**`, `/api/products/{id}/reviews/**`, `/api/reviews/**`, `/api/wishlist/**` và versioned `/api/engagement/v1/**`; consumer `catalog.product.changed` (opt-in), customer snapshot cache on-demand, ArchUnit.
- **Cutover hoàn tất ở tầng edge**: mọi traffic frontend (legacy lẫn versioned) đi qua Spring Cloud Gateway (`gateway-service`) tới service sở hữu; Gateway chặn toàn bộ `/api/*/v1/internal/**` (404). Monolith `Backend/` chỉ còn là mã nguồn tham chiếu/rollback, đã bỏ khỏi `docker-compose.yml`.
- Guest order access token được gửi qua header `X-Order-Access-Token`; query parameter chỉ còn fallback tương thích và Gateway không ghi query string/referrer vào access log.
- Redis cache dùng type allowlist, không deserialize được type ID ngoài application/collection/time đã duyệt.
- JWT bắt buộc có `JWT_SECRET` riêng (không có default trong code), kiểm tra issuer và fail-fast khi dùng secret mẫu.

### Kiến trúc hiện tại

```text
React/Vite
   │
   ▼
Spring Cloud Gateway (services/gateway-service, :8088)
   ├── /api/auth/**, /api/users/**, /api/settings/** ──► Identity Service (:8082) ──┐
   ├── /api/products/**, /api/brands/**, /api/manufacturers/** ─► Catalog (:8081) ─┤ DB1
   ├── /api/cart/**, /api/vouchers/** ─────────────────► Commerce Service (:8083) ─┘
   ├── /api/products/{id}/reviews/**, /api/reviews/**, /api/warranty/**,
   │   /api/notifications/**, /api/wishlist/** ─────────► Engagement Service (:8086) ┐
   ├── /api/orders/** ──────────────────────────────────► Order Service (:8084) ────┤ DB2
   └── /api/payment/** ─────────────────────────────────► Payment Service (:8085) ──┘
       (mỗi nhánh cũng phục vụ contract versioned /api/<svc>/v1/**; internal bị chặn 404)
                                 │
                                 ├── PostgreSQL DB1: techzone_db1 (schemas identity, catalog, commerce)
                                 ├── PostgreSQL DB2: techzone_db2 (schemas orders, payment, engagement)
                                 ├── MinIO (media)
                                 ├── RabbitMQ (event catalog.product.changed)
                                 └── Prometheus (:9090) ◄── scrape /actuator/prometheus
                                       └── Grafana (:3000) dashboard + alert

Frontend không còn gọi monolith: **toàn bộ legacy path `/api/**` và versioned path `/api/<svc>/v1/**` được Gateway route tới service sở hữu**. Mỗi service có role PostgreSQL riêng và chỉ được cấp quyền trên schema của mình; hai database được khởi tạo bởi `Database/DB1/init.sql` và `Database/DB2/init.sql`. Gateway chặn toàn bộ `/api/{catalog,identity,commerce,orders,payment,engagement}/v1/internal/**` ra edge.

Chi tiết lộ trình và chiến lược rollback: [MICROSERVICES_ARCHITECTURE.md](./MICROSERVICES_ARCHITECTURE.md).

## 2. Yêu cầu môi trường

| Công cụ | Phiên bản |
|---|---|
| JDK | 17+ |
| Maven | 3.9+ hoặc dùng `Backend/mvnw.cmd` |
| Node.js | 22+ |
| pnpm | 12.x |
| PostgreSQL | 16+ |
| Docker Compose | Chỉ dùng để chạy hạ tầng/demo; không cần cho kiểm thử web |

## 3. Chạy local bằng môi trường có sẵn

### 3.1. Database và cấu hình

Persistence dùng **2 database PostgreSQL**:

- `techzone_db1`: Identity + Catalog + Commerce (schemas `identity`, `catalog`, `commerce`).
- `techzone_db2`: Order + Payment + Engagement (schemas `orders`, `payment`, `engagement`).

Khởi tạo local bằng 2 file init (hoặc để Docker Compose tự chạy khi volume mới):

```powershell
psql -U postgres -d postgres -f Database/DB1/init.sql
psql -U postgres -d postgres -f Database/DB2/init.sql
```

Mỗi database có thư mục `Database/DB1` hoặc `Database/DB2` gồm `init.sql`, `migrations/` (bản sao migration Flyway của từng service) và `seed/`. Migration chuẩn vẫn do Flyway của từng service sở hữu khi khởi động.

Cấu hình mẫu cho **monolith legacy** (chỉ dùng khi chạy tham chiếu `Backend/`):

```powershell
Copy-Item Backend/.env.example Backend/.env
Copy-Item Frontend/.env.example Frontend/.env
```

Bắt buộc thay trong `Backend/.env`:

```properties
DB_URL=jdbc:postgresql://localhost:5432/techzone_computer
DB_USERNAME=postgres
DB_PASSWORD=<your-password>
JWT_SECRET=<random-secret-at-least-32-characters>
JWT_ISSUER=techzone-computer
VNPAY_TMN_CODE=<your-tmn-code>
VNPAY_HASH_SECRET=<your-hash-secret>
REDIS_SSL=false
```

Không dùng `Database/init.sql` để migration thủ công. File này là tài liệu SQL legacy; Flyway migration mới là nguồn chuẩn.

Backend **không có default cho `JWT_SECRET`** và sẽ không khởi động nếu biến này thiếu hoặc vẫn là giá trị mẫu. Với profile `prod`, ứng dụng còn fail-fast nếu DB password, VNPay secret, CORS origin, secure cookie hoặc trusted-proxy policy chưa được cấu hình an toàn.

`DB_URL`/`DATABASE_URL` được chuẩn hóa trước khi datasource bind (hỗ trợ URL `postgres://` và `jdbc:postgresql://`); credential được đọc riêng từ `DB_USERNAME`/`DB_PASSWORD`. Khi không có URL deployment, cấu hình Spring datasource chuẩn vẫn được giữ nguyên.

### 3.2. Backend (legacy reference, không chạy trong Compose)

```powershell
cd Backend
.\mvnw.cmd spring-boot:run
```

Ứng dụng tự chạy Flyway `V1–V13`, sau đó Hibernate chỉ validate schema. API dùng `http://localhost:2433` khi copy `Backend/.env.example` (`PORT=2433`), hoặc `http://localhost:8080` khi không có file `.env`; cần `JWT_SECRET` hợp lệ trước khi start.

Tài liệu API: `http://localhost:<port>/swagger-ui/index.html`

### 3.3. Frontend

```powershell
cd Frontend
pnpm install
pnpm dev
```

Frontend dùng `VITE_API_URL`. Khi chạy full stack, trỏ về Gateway `http://localhost:8088`; nếu để trống, Vite proxy `/api` tới backend local cấu hình trong `vite.config.ts`.

### 3.4. Catalog Service (chạy local)

```powershell
cd services/catalog-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_db1'
$env:DB_USERNAME='catalog_svc'
$env:DB_PASSWORD='catalog_local_password'
$env:JWT_SECRET='<random-secret-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:INTERNAL_API_KEY='<internal-key>'
$env:SERVER_PORT='8081'
mvn.cmd spring-boot:run
```

Service dùng Clean Architecture: `domain` không framework, `application` chỉ phụ thuộc domain port, `infrastructure` hiện thực JPA port và `interfaces` chỉ gọi use case. `CatalogArchitectureTest` enforce các ranh giới này bằng ArchUnit.

API:

- Legacy (frontend dùng trực tiếp qua Gateway): `GET/POST/PUT/DELETE /api/products/**` (gồm categories, bestsellers, latest, trending-searches, ảnh sản phẩm), `GET/POST/PUT/DELETE /api/brands/**`, `GET/POST/PUT/DELETE /api/manufacturers/**`.
- Versioned: `GET /api/catalog/v1/products?search=&category=`, `GET /api/catalog/v1/products/{id}`, `GET /api/catalog/v1/products/categories`, `GET /api/catalog/v1/products/bestsellers`, `GET /api/catalog/v1/products/latest`.

Flyway của Catalog dùng schema `catalog` và history `catalog.catalog_flyway_schema_history`. `V1` tạo read model; `V2` backfill chuyển tiếp một lần từ `public.products`; `V3` bổ sung inbox/projection metadata/audit; `V4` mở rộng ownership đầy đủ (product writes, gallery, brands, manufacturers, trending searches, transactional outbox). Script đối soát: `services/catalog-service/scripts/catalog-sync.sql` và `catalog-reconciliation.sql`.

### Catalog events / live-sync

Catalog hiện là **write source** cho product/brand/manufacturer: mọi thay đổi ghi product + ảnh + outbox trong cùng transaction. Outbox relay được bật bằng `CATALOG_PUBLISHER_ENABLED=true` (mặc định bật trong Compose) để publish `catalog.product.changed` ra RabbitMQ exchange `techzone.events`. Các service Commerce/Order/Engagement tiêu thụ event để đồng bộ snapshot cục bộ qua `PRODUCT_SNAPSHOT_CONSUMER_ENABLED=true`.

Consumer legacy `catalog.product.changed` trong Catalog (`CATALOG_MESSAGING_ENABLED`, mặc định tắt) chỉ dùng khi còn chạy monolith như nguồn ghi cũ; khi Catalog đã sở hữu ghi thì để tắt hoặc đảm bảo metadata own-write tránh ghi đè.

Flow:
- Product mutation ở Catalog enqueue event vào `catalog.outbox_events` cùng transaction.
- Outbox relay publish ra RabbitMQ exchange `techzone.events`, chỉ đánh dấu `PUBLISHED` sau publisher confirm.
- Consumer (nếu bật) parse envelope, kiểm tra payload hash, chốt inbox + projection mutation + audit cùng transaction (advisory lock theo product), rồi xác nhận.
- Event trùng (DUPLICATE) không gây mutation mới. Event ID hoặc source version được dùng lại với payload khác bị conflict, đánh dấu inbox `REJECTED`, ghi `event_conflicts`, không ghi đè read model. Envelope-invalid bị reject sang DLQ.
- Bounded retry cho projection failure; sau attempts hết vào DLQ. Admin có thể đối soát qua reconciliation script và requeue sau khi sửa.

Cấu hình liên quan:
- Catalog: `CATALOG_PUBLISHER_ENABLED`, `CATALOG_OUTBOX_POLL_MS`, `CATALOG_MESSAGING_ENABLED`, `CATALOG_RABBIT_HEALTH_ENABLED`, `RABBITMQ_HOST/PORT/USERNAME/PASSWORD`, `CATALOG_EVENTS_*`, `MINIO_ENDPOINT/ACCESS_KEY/SECRET_KEY/BUCKET`.
- Commerce/Order/Engagement: `PRODUCT_SNAPSHOT_CONSUMER_ENABLED=true` để bật consumer `catalog.product.changed`; mỗi service có durable queue riêng (`commerce.product-events.v1`, `orders.product-events.v1`, `engagement.product-events.v1`) + DLQ `<queue>.dlq`.
- Payment: `ORDER_SERVICE_BASE_URL`, `INTERNAL_API_KEY`, `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET`, `VNPAY_URL`, `VNPAY_RETURN_URL`.
- Monolith legacy (chỉ khi chạy tham chiếu): `CATALOG_EVENTS_ENABLED`, `CATALOG_EVENTS_EXCHANGE`, `CATALOG_EVENTS_CONFIRM_TIMEOUT_MS`, `CATALOG_EVENTS_FIXED_DELAY_MS`.

### Hai database hợp nhất và backfill một lần

- **DB1 = `techzone_db1`**: schemas `identity`, `catalog`, `commerce`; role `identity_svc`, `catalog_svc`, `commerce_svc`.
- **DB2 = `techzone_db2`**: schemas `orders`, `payment`, `engagement`; role `orders_svc`, `payment_svc`, `engagement_svc`.
- Compose mount `Database/DB1/init.sql` và `Database/DB2/init.sql` vào `/docker-entrypoint-initdb.d/` để tạo đúng 2 database, schema và role. Mỗi service dùng `DB_URL`/`DB_USERNAME`/`DB_PASSWORD` riêng và chỉ có quyền trên schema của mình; không đọc chéo schema service khác lúc runtime.
- Trên môi trường không dùng compose: chạy `Database/DB1/init.sql` và `Database/DB2/init.sql` bằng `postgres`, sau đó chạy một lần `Database/scripts/backfill-service-databases.ps1` để copy các bảng `public.*` liên quan từ monolith nguồn vào `public` của DB1/DB2 **trước lần khởi động đầu tiên** để Flyway `V2/V4` backfill vào schema riêng. Script không ghi vào database monolith.
- Sau backfill, bật `CATALOG_PUBLISHER_ENABLED=true` và `PRODUCT_SNAPSHOT_CONSUMER_ENABLED=true` để product snapshot tiếp tục đồng bộ qua RabbitMQ; customer snapshot của Engagement được refresh on-demand qua Identity internal API và cache lại.

## 4. Kiểm thử

### Backend

```powershell
cd Backend
.\mvnw.cmd clean test
```

Integration test migration cần PostgreSQL. Truyền thông số database khi chạy test:

```powershell
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_computer'
$env:DB_USERNAME='postgres'
$env:DB_PASSWORD='123'
.\mvnw.cmd test
```

Rehearsal migration phải chạy trên database sạch. Sau khi tạo database tạm, chạy `DbMigrateRunnerTest` với `DB_URL` trỏ tới database đó; test xác nhận Flyway đủ `V1–V13`, JPA validate schema và index/constraint mới. Xóa database tạm sau khi kiểm thử.

Các test quan trọng:

- `DbMigrateRunnerTest`: Flyway history, bảng/index reliability, idempotent outbox insert, column của atomic capture/compensation và composite FK tài chính.
- `CartServiceTest`: ownership/merge guest-cart, giới hạn tồn kho.
- `OrderServiceTest`: scoped idempotency, state machine, atomic capture, compensation theo item, lock product theo ID và chặn overflow tổng tiền/số lượng.
- `VoucherServiceTest`: reservation và usage limit.
- `VNPayServiceTest`: checksum, webhook dedup, payload conflict, amount mismatch, late failure callback và lỗi xử lý có thể retry.
- `VNPayPaymentIdempotencyTest`: request-hash conflict, trả lại payment session gốc, session hết hạn.
- `PaymentRefundServiceTest`, `PaymentReconciliationServiceTest`: refund work item theo transaction, thứ tự khóa transaction → advisory, capture bị bỏ sót và duplicate capture.
- `OutboxEventProcessorTest`, `OutboxRecoveryServiceTest`: fencing token, retry/backoff, payment-critical retry và admin recovery audit.
- `OrderExpirationProcessorTest`: timeout transition và outbox event cùng transaction.
- `OrderControllerAccessTokenTest`: ưu tiên header access token và không để guest đọc đơn của người khác.
- `RedisConfigTest`, `DatasourceUrlNormalizerTest`: cache type allowlist và chuẩn hóa datasource an toàn.
- `ProductServiceTest`: soft-delete ẩn khỏi catalog, checkout chặn sản phẩm inactive và chặn overflow bộ đếm tồn kho.
- `VoucherRedemptionTest`: builder giữ đúng mặc định tài chính của voucher reservation.

### Frontend

```powershell
cd Frontend
pnpm exec vitest run
pnpm build
```

Không dùng `pnpm test -- --run`: script `pnpm test` đang chạy Vitest ở watch mode.

### Catalog Service

```powershell
cd services/catalog-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_db1'
$env:DB_USERNAME='catalog_svc'
$env:DB_PASSWORD='catalog_local_password'
$env:JWT_SECRET='<random-secret-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:INTERNAL_API_KEY='<internal-key>'
mvn.cmd test
```

Các service khác chạy tương tự với role/schema của mình trong DB1 hoặc DB2 (`identity_svc`, `commerce_svc`, `orders_svc`, `payment_svc`, `engagement_svc`).

Khi monolith và Catalog cùng chạy, kiểm tra contract parity bằng script không cần npm dependency:

```powershell
$env:MONOLITH_BASE_URL='http://127.0.0.1:18080'
$env:CATALOG_BASE_URL='http://127.0.0.1:18081'
node services/catalog-service/scripts/catalog-contract-check.mjs
```

### Gateway Service

```powershell
cd services/gateway-service
mvn.cmd test
mvn.cmd spring-boot:run
```

Gateway chạy port `8080` (compose map `8088:8080`); có thể override URL downstream bằng `CATALOG_SERVICE_URL`, `IDENTITY_SERVICE_URL`, `COMMERCE_SERVICE_URL`, `ORDER_SERVICE_URL`, `PAYMENT_SERVICE_URL`, `ENGAGEMENT_SERVICE_URL`, `FRONTEND_URL`.

Verification local gần nhất (2026-12-17): 6 service test suite chạy trực tiếp trên 2 database hợp nhất bằng role riêng đều pass — Catalog **31/31**, Identity **34/34**, Commerce **19/19**, Order **19/19**, Payment **13/13**, Engagement **41/41** (tổng **157/157**, 0 failure); Gateway Service **6/6** test pass. `Database/DB1/init.sql` và `Database/DB2/init.sql` đã chạy thật trên PostgreSQL 18 local. Frontend **6/6 test** và production build pass; `docker compose config --quiet` pass. Chưa chạy `docker compose up --build` và E2E trong phiên này vì Docker daemon không bật.

## 5. API quan trọng và idempotency

### Tạo order

```http
POST /api/orders
Authorization: Bearer <customer-token>
Idempotency-Key: checkout-<uuid>
Content-Type: application/json
```

- Cùng key + cùng payload: trả lại order đã tạo, không trừ kho lần hai.
- Cùng key + khác payload hoặc khác customer: `409 Conflict`.
- Key dài 16–128 ký tự, chỉ gồm `A-Z a-z 0-9 . _ : -`; không ghi key vào log ứng dụng.
- Guest checkout nhận signed `accessToken` có hạn 24 giờ để tra cứu đơn và tạo phiên VNPay.

Khi đọc đơn guest, client phải gửi token qua header để không đưa bearer-like secret vào URL/log:

```http
GET /api/orders/123
X-Order-Access-Token: <guest-access-token>
```

`accessToken` query parameter vẫn được backend chấp nhận để tương thích client cũ, nhưng frontend mới không dùng nó.

### Tạo phiên VNPay

```http
POST /api/payment/vnpay/create-payment
Idempotency-Key: payment-<uuid>
Content-Type: application/json
```

Body:

```json
{
  "orderId": 123,
  "bankCode": "NCB",
  "accessToken": "<guest-access-token-or-empty>"
}
```

- Cùng key + cùng order/bank code: trả lại đúng URL thanh toán đã tạo, kể cả khi transaction đã ở trạng thái terminal.
- Cùng key + payload khác: `409 Conflict`.
- Order deadline là nguồn authoritative. Session expiry được giới hạn theo deadline; callback đến muộn tạo `REFUND_REQUIRED`.
- Webhook trùng event key nhưng khác semantic payload bị từ chối để chặn replay gây sai.

### Refund work queue

Admin có thể xem các yêu cầu hoàn tiền đang chờ qua Payment Service (route Gateway `/api/payment/**`):

```http
GET /api/payment/v1/refunds
Authorization: Bearer <admin-token>
```

Các endpoint ADMIN khác của Payment: `/api/payment/v1/transactions`, `/api/payment/v1/transactions/{id}`, `/api/payment/v1/transactions/order/{orderId}`, `/api/payment/v1/webhooks`, `/api/payment/v1/refunds/{id}`.

Backend không tự đánh dấu `COMPLETED`. Việc gọi API hoàn tiền thật của VNPay cần provider adapter hoặc thao tác đối soát có audit; cho tới lúc đó trạng thái là `PENDING`, tránh mất tiền trong im lặng.

Runbook tối thiểu cho operator:

1. Lấy backlog `PENDING` qua endpoint trên và đối chiếu `payment_transactions`/`payment_transaction_events`.
2. Xác minh giao dịch với VNPay theo `provider_reference`; chỉ tạo bản ghi hoàn tiền sau khi có bằng chứng provider.
3. Không sửa trực tiếp `payment_transactions.status` thành `COMPLETED`; ledger và refund work item phải được cập nhật cùng audit.
4. Nếu adapter hoàn tiền chưa có, giữ `PENDING` và chuyển ca xử lý tài chính.

### Đối soát capture

Scheduler `PaymentReconciliationScheduler` quét các transaction `SUCCEEDED`/`REFUND_REQUIRED` chưa gắn vào accepted order capture và chưa có refund work item. Mỗi transaction được xử lý idempotent dưới order row lock:

- Capture hợp lệ được gắn vào order và chuyển sang `PAID`.
- Capture sau deadline hoặc sau cancellation tạo `REFUND_REQUIRED` và refund work item.
- Capture trùng với accepted transaction tạo refund work item riêng cho transaction thừa.

Cấu hình batch và chu kỳ chạy bằng `PAYMENT_RECONCILIATION_BATCH_SIZE`, `PAYMENT_RECONCILIATION_FIXED_DELAY_MS` và `PAYMENT_RECONCILIATION_INITIAL_DELAY_MS`.

### Requeue outbox

Admin requeue event outbox `FAILED` chỉ có trong monolith legacy (`POST /api/internal/outbox/events/123/requeue`, không được Gateway route sau cutover). Với microservices, event lỗi được xử lý qua DLQ/retry của từng service hoặc thao tác vận hành trực tiếp trên bảng outbox của schema sở hữu; endpoint từ chối event không ở trạng thái `FAILED`, reset counter/backoff và ghi audit trong monolith. Payment-critical event không chuyển `FAILED`.

## 6. Vận hành và observability

- Liveness/readiness: `/actuator/health/liveness`, `/actuator/health/readiness`.
- Prometheus: mỗi service expose `/actuator/prometheus` (permitAll trong mạng nội bộ để Prometheus scrape; service không publish port ra host, riêng Gateway chỉ nên hạn chế `/actuator/**` ở ingress production).
- Prometheus scrape 7 job: `gateway-service`, `catalog-service`, `identity-service`, `commerce-service`, `order-service`, `payment-service`, `engagement-service`; config tại `monitoring/prometheus/prometheus.yml`, alert tại `monitoring/prometheus/alerts.yml`.
- Grafana: `http://localhost:3000` (bind loopback, mặc định `admin/admin`, override bằng `GRAFANA_ADMIN_USER`/`GRAFANA_ADMIN_PASSWORD`), datasource Prometheus và dashboard `TechZone Microservices Overview` được provisioning tự động từ `monitoring/grafana/`.
- Mọi response có `X-Correlation-ID`; ID không an toàn từ client sẽ được thay bằng UUID.
- Log ghi `correlationId` qua MDC; outbox lưu cùng correlation id tại thời điểm phát sinh.
- Metrics outbox: `techzone_outbox_events_claimed_total`, `techzone_outbox_events_published_total`, `techzone_outbox_events_failed_total`.
- Payment reconciliation chạy định kỳ; log lỗi giữ nguyên transaction để chu kỳ sau thử lại.
- Outbox recovery lưu audit append-only trong `outbox_event_recovery_audits`; không sửa ledger hoặc trạng thái tài chính trực tiếp.
- Client IP cho rate limit/VNPay lấy từ RemoteIpValve của Tomcat; không tin header forwarding do client tự gửi trực tiếp.
- Gateway access log chỉ ghi path không có query string và không ghi `Referer`, tránh rò `accessToken` của guest.
- Redis cache deserialize dùng type allowlist; type ID không được phép bị từ chối thay vì khởi tạo class tùy ý.
- Profile `prod` yêu cầu `TRUSTED_PROXY_REGEX` rõ ràng. Dùng `^$` nếu app không có reverse proxy; nếu có proxy, chỉ trust đúng IP/range của proxy đó.
- Graceful shutdown và timeout shutdown phase được cấu hình.
- Rabbit health mặc định không làm backend fail khi broker chưa được bật.

## 7. Gateway / hạ tầng Compose

`services/gateway-service` (Spring Cloud Gateway WebFlux) cung cấp edge routing, timeout, rate limit, correlation propagation và metrics cho toàn bộ traffic. `gateway/nginx.conf` chỉ còn là cấu hình tham chiếu lịch sử, không được Compose sử dụng. Compose **không còn service `backend`** (monolith chỉ giữ mã nguồn tham chiếu):

```powershell
docker compose up -d postgres minio rabbitmq
docker compose up -d --build catalog-service identity-service commerce-service order-service payment-service engagement-service frontend gateway-service prometheus grafana
# hoặc toàn bộ:
docker compose up -d --build
```

Lưu ý: danh sách database/role chỉ được tạo khi volume `postgres_data` mới. Nếu volume cũ còn 6 database riêng, chạy `docker compose down -v` (mất dữ liệu local) trước khi khởi động lại.

Các URL:

- Gateway (entry point duy nhất của web demo): `http://localhost:8088`
- Prometheus (chỉ bind loopback): `http://localhost:9090`, alert rules tại `http://localhost:9090/alerts`
- Grafana (chỉ bind loopback): `http://localhost:3000`, dashboard `TechZone → TechZone Microservices Overview`
- RabbitMQ management (chỉ bind loopback): `http://localhost:15672`
- PostgreSQL/MinIO/RabbitMQ (chỉ bind loopback): `localhost:5432/9000/5672`; MinIO console `http://localhost:9001`

Compose không publish trực tiếp service nội bộ hoặc frontend; request web phải đi qua Gateway để không bypass correlation ID, timeout và rate-limit edge.

Gateway route đầy đủ:

- Identity: `/api/auth/**` (login/register rate limit), `/api/users/**`, `/api/settings/**`, `/api/identity/**` → `identity-service`.
- Catalog: `/api/products/**` (trừ reviews), `/api/brands/**`, `/api/manufacturers/**`, `/api/catalog/**` → `catalog-service`.
- Commerce: `/api/cart/**`, `/api/vouchers/**`, `/api/commerce/**` → `commerce-service`.
- Order: `/api/orders/**` (gồm versioned) → `order-service`.
- Payment: `/api/payment/**` (gồm `vnpay/**` và versioned) → `payment-service`.
- Engagement: `/api/products/{id}/reviews/**`, `/api/reviews/**`, `/api/warranty/**`, `/api/notifications/**`, `/api/wishlist/**`, `/api/engagement/**` → `engagement-service`.
- Mọi `/api/{catalog,identity,commerce,orders,payment,engagement}/v1/internal/**` trả `404` tại edge; path `/api/**` không thuộc route nào cũng trả `404` (không còn fallback monolith).
- `/api/catalog` (không có subpath) redirect `308` sang `/api/catalog/v1/products`.
- Rate limit tại edge: `10 req/s/IP` cho login/register, `40 req/s/IP` cho API khác (in-memory, phù hợp demo single-replica; production nên chuyển sang Redis/ingress limiter).

`Backend/.dockerignore` và `Frontend/.dockerignore` loại `.env`, build output và local artifact khỏi Docker build context; chỉ `.env.example` được giữ lại làm tài liệu cấu hình.

Không chạy service/frontend bằng Docker trong quy trình kiểm thử ứng dụng; dùng JDK/Maven và Node/pnpm native.

## 8. Quy tắc migration và rollback

1. Migration chỉ tiến, không sửa file đã áp dụng trên môi trường dùng chung.
2. Mỗi thay đổi schema phải kèm migration mới và tương thích với code cũ trong thời gian deploy.
3. Dữ liệu chuyển dịch theo **expand → migrate → contract**.
4. Trước migration lớn: backup, kiểm tra volume, rehearsal trên database copy.
5. Rollback ưu tiên rollback code/route; chỉ revert schema khi migration đã được thiết kế theo hướng backward-compatible.
6. Không bật big-bang, không tách toàn bộ module cùng lúc.
7. `V11` bổ sung payment request hash, URL phiên thanh toán và correlation id của outbox.
8. `V12` bổ sung atomic capture link, checkout owner, compensation theo item và outbox recovery audit; migration cũ không được sửa sau khi đã áp dụng.
9. `V13` thêm composite foreign key buộc capture/refund transaction thuộc đúng order và mở rộng cột checkout idempotency owner; migration cũ không được sửa sau khi đã áp dụng.
10. Flyway của Catalog là authority riêng cho schema `catalog`; không dùng Flyway của monolith để sửa schema của service mới.

## 9. Lưu ý vận hành hiện tại

- Persistence đã hợp nhất thành **2 database** (`techzone_db1`, `techzone_db2`), mỗi DB chứa 3 schema service với role riêng; không còn 6 database rời.
- RabbitMQ đã có outbox relay cho Catalog (`CATALOG_PUBLISHER_ENABLED`) và consumer snapshot ở Commerce/Order/Engagement; outbox của Order/Payment vẫn chỉ ghi bảng, chưa có relay RabbitMQ, và producer notification của Engagement chưa triển khai.
- Chưa có service discovery; Gateway dùng route tĩnh để tránh thêm dependency vô ích.
- `docker-compose.yml` là profile local/demo: secret mặc định chỉ dành cho local, production phải dùng secret/config riêng và profile `prod`.
- Refund provider chưa được tự động hóa vì API hoàn tiền phụ thuộc cấu hình merchant VNPay.
- Credential VNPay cũ vẫn còn trong Git history. Phải rotate tại provider trước khi triển khai; việc rewrite history cần phê duyệt riêng vì thay đổi commit hash và force-push.
- `services/gateway-service` có test context load + filter (internal 404, unknown API 404, correlation ID, rate limit) và CI job Maven verify. `gateway/nginx.conf` legacy chỉ còn tham chiếu; không dùng trong runtime.
- Traffic frontend đã được route hoàn toàn sang microservices qua Spring Cloud Gateway; chưa có E2E test full-stack tự động ở môi trường Docker trong phiên này vì Docker daemon không chạy. Cần chạy `docker compose up --build`, smoke test các luồng login/sản phẩm/giỏ hàng/đơn thanh toán/bảo hành, đồng thời mở Prometheus targets và Grafana dashboard để xác nhận đủ 7 service `UP` trước khi triển khai thật.
- Monolith `Backend/` vẫn được giữ nguyên trong repo làm tham chiếu/rollback; nếu cần rollback khẩn cấp có thể khôi phục service `backend` và route Gateway về monolith (kèm database `techzone_computer` cũ).

## 10. License

Dự án phục vụ mục đích học tập và nghiên cứu.
