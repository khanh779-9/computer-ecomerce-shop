# TechZone Computer E-Commerce

> Nền tảng thương mại điện tử dành cho máy tính, linh kiện và thiết bị ngoại vi. Backend hiện là **modular monolith** đang được chuyển đổi an toàn sang microservices theo **Strangler Fig**, không big-bang.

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
- Có `X-Correlation-ID`, Actuator/Prometheus, healthchecks, CI cho backend và frontend; client IP chỉ được lấy qua proxy tin cậy.
- Đã dựng **Catalog Service candidate** theo Clean Architecture tại `services/catalog-service`: schema `catalog` riêng, Flyway history riêng, contract `/api/catalog/v1/**`, backfill/reconciliation và ArchUnit để enforce dependency rule.
- Guest order access token được gửi qua header `X-Order-Access-Token`; query parameter chỉ còn fallback tương thích và Gateway không ghi query string/referrer vào access log.
- Redis cache dùng type allowlist, không deserialize được type ID ngoài application/collection/time đã duyệt.
- JWT bắt buộc có `JWT_SECRET` riêng (không có default trong code), kiểm tra issuer và fail-fast khi dùng secret mẫu.

### Kiến trúc hiện tại

```text
React/Vite
   │
   ▼
Nginx reverse proxy / Gateway edge (gateway/nginx.conf)
   ├── /api/catalog/v1/** ──► Catalog Service candidate (:8081)
   │                        └── schema PostgreSQL "catalog"
   └── user traffic ────────► Spring Boot modular monolith
                              ├── user / auth
                              ├── product / catalog (write source + fallback)
                              ├── cart / order / voucher
                              ├── payment / VNPay
                              ├── warranty / review / wishlist
                              └── outbox / inbox / observability
                                 │
                                 ├── PostgreSQL (hiện tại)
                                 ├── Redis (cache, rate limit)
                                 ├── MinIO (media)
                                 └── RabbitMQ (hạ tầng đã chuẩn bị cho giai đoạn tách service)
```

Catalog candidate hiện chỉ phục vụ contract versioned và shadow read; **frontend vẫn nhận response từ monolith**, chưa có user-traffic cutover.

Chi tiết lộ trình và chiến lược rollback: [MICROSERVICES_ARCHITECTURE.md](./MICROSERVICES_ARCHITECTURE.md).

## 2. Yêu cầu môi trường

| Công cụ | Phiên bản |
|---|---|
| JDK | 17+ |
| Maven | 3.9+ hoặc dùng `Backend/mvnw.cmd` |
| Node.js | 22+ |
| pnpm | 12.x |
| PostgreSQL | 16+ |
| Redis | 7+ |
| Docker Compose | Chỉ dùng để chạy hạ tầng/demo; không cần cho kiểm thử web |

## 3. Chạy local bằng môi trường có sẵn

### 3.1. Database và cấu hình

Tạo database rỗng:

```powershell
createdb -U postgres techzone_computer
```

Sao chép cấu hình mẫu:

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

### 3.2. Backend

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

Frontend dùng `VITE_API_URL`; nếu để trống, Vite proxy `/api` tới backend local.

### 3.4. Catalog Service candidate

```powershell
cd services/catalog-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_computer'
$env:DB_USERNAME='postgres'
$env:DB_PASSWORD='123'
$env:SERVER_PORT='8081'
mvn.cmd spring-boot:run
```

Service dùng Clean Architecture: `domain` không framework, `application` chỉ phụ thuộc domain port, `infrastructure` hiện thực JPA port và `interfaces` chỉ gọi use case. `CatalogArchitectureTest` enforce các ranh giới này bằng ArchUnit.

API candidate:

- `GET /api/catalog/v1/products?search=&category=`
- `GET /api/catalog/v1/products/{id}`
- `GET /api/catalog/v1/products/categories`
- `GET /api/catalog/v1/products/bestsellers`
- `GET /api/catalog/v1/products/latest`

Flyway của Catalog dùng schema `catalog` và history `catalog.catalog_flyway_schema_history`. `V1` tạo read model; `V2` backfill chuyển tiếp một lần từ `public.products`. `V3` bổ sung inbox, projection version, projection audit, semantic conflict audit và rejection audit. Trước shadow/canary, chạy `services/catalog-service/scripts/catalog-sync.sql` và `catalog-reconciliation.sql`.

### Catalog live-sync (opt-in)

Live-sync giữa monolith và Catalog **mặc định tắt** (`CATALOG_EVENTS_ENABLED=false` ở backend, `CATALOG_MESSAGING_ENABLED=false` ở Catalog). Monolith vẫn là write source duy nhất; Catalog nhận full snapshot qua transactional outbox + RabbitMQ khi operator bật opt-in.

Flow:
- Product mutation ở monolith tăng `catalog_version` và enqueue event vào outbox (`delivery_scope = EXTERNAL`) cùng transaction.
- Outbox processor publish ra RabbitMQ exchange `techzone.events`, chỉ đánh dấu `PUBLISHED` sau publisher confirm và mandatory-return check.
- Catalog consumer parse envelope, kiểm tra payload hash, chốt inbox + projection mutation + audit cùng transaction (advisory lock theo product), rồi xác nhận.
- Event trùng (DUPLICATE) không gây mutation mới. Event ID hoặc source version được dùng lại với payload khác bị conflict, đánh dấu inbox `REJECTED`, ghi `event_conflicts`, không ghi đè read model. Envelope-invalid bị reject sang DLQ.
- Bounded retry cho projection failure; sau attempts hết vào DLQ. Admin có thể đối soát qua reconciliation script và requeue sau khi sửa.

Cấu hình liên quan (xem `.env.example`):
- Backend: `CATALOG_EVENTS_ENABLED`, `CATALOG_EVENTS_EXCHANGE`, `CATALOG_EVENTS_CONFIRM_TIMEOUT_MS`, `CATALOG_EVENTS_FIXED_DELAY_MS`.
- Catalog: `CATALOG_MESSAGING_ENABLED`, `CATALOG_RABBIT_HEALTH_ENABLED`, `RABBITMQ_HOST/PORT/USERNAME/PASSWORD`, `CATALOG_EVENTS_*`.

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
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_computer'
$env:DB_USERNAME='postgres'
$env:DB_PASSWORD='123'
mvn.cmd test
```

Khi monolith và Catalog cùng chạy, kiểm tra contract parity bằng script không cần npm dependency:

```powershell
$env:MONOLITH_BASE_URL='http://127.0.0.1:18080'
$env:CATALOG_BASE_URL='http://127.0.0.1:18081'
node services/catalog-service/scripts/catalog-contract-check.mjs
```

Verification local gần nhất (2026-12-16): backend **146/146 test**, Catalog **31/31 test**, frontend **6/6 test**, production build, Compose config và `nginx -t` đều pass. Clean-database rehearsal chạy monolith `V1–V14` rồi Catalog `V1–V3`, sau đó contract parity pass; Catalog data parity là **36/36 active, 0 mismatch** cho products/categories/bestsellers/latest/detail. CI đã có job `catalog-live-sync` chạy outbox → RabbitMQ confirm → inbox/projection với RabbitMQ container, bao gồm duplicate idempotency, conflict audit và invalid-envelope DLQ.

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

Admin có thể xem các yêu cầu hoàn tiền đang chờ:

```http
GET /api/internal/payment/refunds
Authorization: Bearer <admin-token>
```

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

Admin có thể requeue event outbox ở trạng thái `FAILED`:

```http
POST /api/internal/outbox/events/123/requeue
Authorization: Bearer <admin-token>
Content-Type: application/json

{
  "reason": "Đã sửa lỗi projection, replay event"
}
```

Endpoint từ chối event không ở trạng thái `FAILED`, reset counter/backoff và ghi actor, reason, timestamp vào `outbox_event_recovery_audits`. Payment-critical event không chuyển `FAILED`, nên operator không requeue các event này.

## 6. Vận hành và observability

- Liveness/readiness: `/actuator/health/liveness`, `/actuator/health/readiness`.
- Prometheus: `/actuator/prometheus` (yêu cầu token `ADMIN`).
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

`gateway/nginx.conf` cung cấp edge routing, timeout, rate limit và correlation propagation. Compose chỉ khai báo cấu hình:

```powershell
docker compose up -d postgres redis minio rabbitmq
docker compose up -d --build backend catalog-service frontend gateway
```

Các URL:

- Gateway (entry point duy nhất của web demo): `http://localhost:8088`
- RabbitMQ management (chỉ bind loopback): `http://localhost:15672`
- PostgreSQL/Redis/MinIO/RabbitMQ (chỉ bind loopback): `localhost:5432/6379/9000/5672`

Compose không publish trực tiếp backend, Catalog hoặc frontend; request web phải đi qua Gateway để không bypass correlation ID, timeout và rate-limit edge. Các service nội bộ vẫn giao tiếp qua Docker network.

Gateway hiện có hai hành vi tách biệt:

- `/api/catalog/**` trỏ tới Catalog candidate.
- `/api/products`, `/categories`, `/bestsellers`, `/latest` vẫn trả từ monolith, đồng thời mirror read-only sang Catalog. Lỗi mirror không thay đổi user response.

Gateway **không phụ thuộc health của Catalog** để khởi động. Nếu candidate lỗi, traffic fallback của monolith vẫn phải hoạt động.

`Backend/.dockerignore` và `Frontend/.dockerignore` loại `.env`, build output và local artifact khỏi Docker build context; chỉ `.env.example` được giữ lại làm tài liệu cấu hình.

Không chạy backend/frontend bằng Docker trong quy trình kiểm thử ứng dụng; dùng JDK/Maven và Node/pnpm native.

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

- Vẫn dùng một PostgreSQL instance và các bảng hiện tại; chưa tạo 7 database.
- RabbitMQ đã có topology hạ tầng nhưng outbox hiện phục vụ projection nội bộ; publish xuyên service được bật ở giai đoạn tách Order/Payment.
- Chưa có service discovery; Gateway dùng route tĩnh để tránh thêm dependency vô ích.
- `docker-compose.yml` là profile local/demo: secret mặc định chỉ dành cho local, production phải dùng secret/config riêng và profile `prod`.
- Refund provider chưa được tự động hóa vì API hoàn tiền phụ thuộc cấu hình merchant VNPay.
- Credential VNPay cũ vẫn còn trong Git history. Phải rotate tại provider trước khi triển khai; việc rewrite history cần phê duyệt riêng vì thay đổi commit hash và force-push.
- `gateway/nginx.conf` đã pass `nginx -t` bằng image `nginx:1.27-alpine` và CI có job validate config. Vẫn phải chạy lại validation trên đúng image/deploy artifact trước mỗi lần đổi traffic.
- Catalog candidate đã có data/HTTP parity local nhưng chưa có canary, SLO baseline hoặc rollback rehearsal ở staging; vì vậy chưa được chuyển traffic người dùng từ monolith. Live-sync outbox/inbox đã dựng và CI có job kiểm thử, nhưng chỉ bật khi operator opt-in (`CATALOG_*_ENABLED=true`) và đã xem xét runbook DLQ/reconciliation/rollback.

## 10. License

Dự án phục vụ mục đích học tập và nghiên cứu.
