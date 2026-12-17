# Kiến trúc chuyển đổi Microservices theo Strangler Fig

> Tài liệu này mô tả lộ trình **tách modular monolith sang microservices** đã hoàn tất. Monolith cũ đã được xoá khỏi repository; hệ thống hiện chạy 6 service độc lập phía sau Spring Cloud Gateway, với lịch sử thiết kế/rollback được giữ lại trong tài liệu.

## 0. Hai database hợp nhất, schema theo service (đã dựng)

- Persistence được hợp nhất thành **2 PostgreSQL database**, mỗi service vẫn sở hữu schema + role + Flyway history riêng:
  - **DB1 = `techzone_db1`**: `identity` (`identity_svc`), `catalog` (`catalog_svc`), `commerce` (`commerce_svc`).
  - **DB2 = `techzone_db2`**: `orders` (`orders_svc`), `payment` (`payment_svc`), `engagement` (`engagement_svc`).
- `Database/DB1/init.sql` và `Database/DB2/init.sql` tạo role, database, schema (owner đúng role), cấp quyền và chặn role service này truy cập schema service khác. Mỗi thư mục DB có thêm `migrations/` và `seed/`. Compose mount trực tiếp 2 file init này; `Database/init/01-service-databases.sql` chỉ còn là wrapper tương thích.
- Runtime không đọc/ghi chéo schema của service khác; tích hợp qua HTTP internal (`X-Internal-Token`) hoặc event RabbitMQ.
- Backfill một lần từ database monolith cũ (nếu cần di trú dữ liệu): chạy `Database/scripts/backfill-service-databases.ps1` trước lần khởi động đầu tiên để copy các bảng legacy `public.*` cần thiết vào `public` của DB1/DB2; Flyway `V2/V4` của từng service copy tiếp vào schema riêng. Script không ghi vào database nguồn.

## 1. Nguyên tắc bất di bất dịch

1. **Strangler Fig**: route từng nhóm endpoint sang service mới; sau cutover, monolith đã được xoá hoàn toàn và mọi traffic đi qua Gateway tới microservices.
2. **Expand–migrate–contract**: không phá schema/contract cũ trong cùng một deploy.
3. **At-least-once events + idempotent consumers**: outbox, inbox, unique event key.
4. **Không ACID xuyên database**: Saga + compensation; không dùng 2PC.
5. **Rollback phải là một thao tác định tuyến/config**, không phải restore toàn bộ database.
6. **Không big-bang**: mỗi milestone có thể dừng, đo và rollback độc lập.
7. **Không thêm dependency vô ích**: giai đoạn đầu dùng static route và PostgreSQL schemas; chưa cần Eureka/Consul.

## 2. Trạng thái thực tế (2026-12)

| Hạng mục | Trạng thái | Bằng chứng/ghi chú |
|---|---|---|
| Flyway migration authority | Hoàn tất | `V1–V13`, `ddl-auto=validate`; rehearsal DB sạch đã chạy |
| Cart ownership/IDOR | Hoàn tất | JWT customer hoặc HttpOnly guest cookie |
| Checkout idempotency | Hoàn tất | owner customer/guest + advisory lock + request hash + unique index |
| Order state/compensation | Hoàn tất | timeout, soft delete, compensation tồn kho theo item và voucher |
| Voucher reservation | Hoàn tất | global/per-customer limit, `RESERVED→USED/RELEASED` |
| VNPay ledger/inbox | Hoàn tất | transaction ledger, webhook dedup, semantic payload hash, audit trail |
| Payment session idempotency | Hoàn tất | request hash + advisory lock + unique index + stored URL |
| Atomic payment capture | Hoàn tất | order row lock + provider timestamp + accepted capture link |
| Financial reference integrity | Hoàn tất | composite FK buộc capture/refund transaction thuộc đúng order |
| Payment reconciliation | Hoàn tất | scheduled, idempotent; capture bị bỏ sót được gắn hoặc tạo refund work item |
| Outbox claim/retry | Hoàn tất | `SKIP LOCKED`, fencing token, stale recovery, backoff |
| Outbox dead-letter recovery | Hoàn tất | payment event retry vô hạn; admin requeue có audit append-only |
| Refund an toàn | Hoàn tất một phần | durable PENDING work item theo transaction; provider refund adapter còn lại |
| Correlation/metrics | Hoàn tất | `X-Correlation-ID`, Actuator/Prometheus (7 service), Grafana dashboard + alert rules |
| JWT trust boundary | Hoàn tất | secret bắt buộc, issuer validation, production fail-fast |
| Trusted-proxy policy | Hoàn tất | exact proxy regex; không fallback raw forwarding header |
| Guest order access | Hoàn tất | signed token qua `X-Order-Access-Token`; query chỉ là compatibility fallback |
| Cache deserialization | Hoàn tất | Redis type allowlist, không dùng laissez-faire/default typing toàn phạm vi |
| Edge Gateway | Đã cutover | `services/gateway-service` (Spring Cloud Gateway WebFlux) route toàn bộ legacy + versioned path tới 6 service, chặn internal/unknown API 404, propagate correlation ID, rate limit; test 6/6 pass; Compose chỉ publish edge |
| Monitoring | Đã dựng | Prometheus scrape 7 service, alert rules + Grafana provisioning/dashboard trong `monitoring/`; compose bind loopback 9090/3000 |
| Database layout | Đã hợp nhất 2 DB | DB1 (identity/catalog/commerce) + DB2 (orders/payment/engagement), init scripts đã chạy thật trên PostgreSQL 18 local |
| Catalog service | Đã cutover | `services/catalog-service`, sở hữu write product/brand/manufacturer/gallery/trending + outbox, phục vụ legacy `/api/products/**`, `/api/brands/**`, `/api/manufacturers/**` và versioned `/api/catalog/v1/**` |
| Catalog backfill/reconciliation | Đã dựng, cần live sync | V1–V2, sync/reconciliation SQL; clean DB + local đều 36/36 active, 0 mismatch |
| Catalog contract parity | Pass local | products/categories/bestsellers/latest/detail cùng status/payload |
| CI | Cấu hình xong | 6 service Maven verify + Gateway Service Maven verify + Vitest + frontend build + Prometheus/Grafana config check + Compose config |
| Catalog live-sync | Đã dựng, CI kiểm thử | outbox → RabbitMQ confirm → inbox/projection; duplicate, conflict, DLQ; opt-in `CATALOG_*_ENABLED` |
| Identity service | Đã cutover | `services/identity-service`, schema `identity` (DB1), legacy `/api/auth/**`, `/api/users/**`, `/api/settings/**` + versioned `/api/identity/v1/**`; employee CRUD, địa chỉ, settings; cộng điểm cập nhật hạng |
| Commerce service | Đã cutover | `services/commerce-service`, schema `commerce` (DB1), legacy `/api/cart/**`, `/api/vouchers/**` + versioned `/api/commerce/v1/**`, internal redemption bảo vệ `X-Internal-Token` |
| Order service | Đã cutover | `services/order-service`, schema `orders` (DB2), legacy `/api/orders/**` + versioned `/api/orders/v1/orders/**`, checkout/idempotency/state machine, voucher qua HTTP Commerce, inventory snapshot cục bộ, outbox `payment.expired` |
| Payment service | Đã cutover | `services/payment-service`, schema `payment` (DB2), legacy `/api/payment/vnpay/**` + versioned `/api/payment/v1/**` (VNPay create/callback/IPN, read/ops ADMIN) |
| Engagement service | Đã cutover | `services/engagement-service`, schema `engagement` (DB2), legacy warranty/notifications/reviews/wishlist + versioned `/api/engagement/v1/**`, snapshot product/customer |
| Rabbit cross-service publish | Một phần | Catalog outbox relay publish `catalog.product.changed` (`CATALOG_PUBLISHER_ENABLED`); consumer snapshot Commerce/Order/Engagement opt-in; Order/Payment chưa có relay outbox, Engagement chưa có producer notification |
| Test suites | Pass local trên DB1/DB2 | Catalog 31, Identity 34, Commerce 19, Order 19, Payment 13, Engagement 41 = 157/157 với role riêng trên 2 database hợp nhất |

## 3. Kiến trúc đích

```text
Clients
  │
  ▼
Edge Gateway / Spring Cloud Gateway
  │  route tĩnh ban đầu, sau đó route theo bounded context
  │
  ├── Identity Service
  ├── Catalog Service
  ├── Commerce Service (Promotion + Cart)
  ├── Order Service
  ├── Payment Service
  └── Engagement Service (Warranty + Notification)
  │
  ├── PostgreSQL DB1: schemas identity | catalog | commerce (role riêng từng schema)
  ├── PostgreSQL DB2: schemas orders | payment | engagement (role riêng từng schema)
  ├── RabbitMQ: topic exchange + outbox/inbox
  ├── Object storage/MinIO
  └── Prometheus + Grafana: scrape `/actuator/prometheus`, dashboard + alert
```

### Ownership dữ liệu hiện tại

```text
techzone_db1
├── identity   (identity_svc)
├── catalog    (catalog_svc)
└── commerce   (commerce_svc)

techzone_db2
├── orders     (orders_svc)
├── payment    (payment_svc)
└── engagement (engagement_svc)
```

Hai database giảm chi phí vận hành so với 6 instance nhưng vẫn giữ ranh giới dữ liệu bằng schema + role + Flyway history riêng; không service nào được cấp quyền chéo schema khác. Monolith `Backend/` đã được xoá khỏi repository sau khi hoàn tất cutover.

## 4. Năm milestone chuyển đổi

### Milestone 0 — Reliability baseline (đã làm)

**Mục tiêu**: làm monolith đủ chắc để trở thành strangler target.

- Flyway, schema validation, seed deterministic.
- Authenticated/guest ownership rõ ràng.
- Idempotency, state machine, timeout, compensation.
- Payment webhook inbox/ledger/audit; callback bất thường phải rollback để provider retry.
- Payment session idempotency với request hash và stored URL.
- Checkout idempotency scoped theo customer hoặc opaque guest cart session.
- Atomic order timeout transition + outbox event; race với payment không sinh expiry event giả.
- Payment capture chạy dưới order row lock; provider timestamp quyết định capture hợp lệ so với deadline.
- Một order giữ một accepted capture; capture thừa tạo refund work item riêng theo transaction.
- Payment failure của một attempt không hủy order; deadline mới là timeout authoritative.
- Reconciliation định kỳ xử lý capture chưa gắn accepted order capture.
- Outbox concurrency/retry/fencing, refund queue và audited admin recovery.
- Compensation tồn kho ghi theo từng order item; soft-delete giữ tham chiếu tài chính và ẩn product inactive khỏi public catalog.
- Financial arithmetic dùng checked math; checkout khóa product theo ID tăng dần, refund khóa payment transaction trước advisory lock.
- Composite FK chặn capture/refund transaction không thuộc order; idempotency owner đủ rộng cho legacy key.
- JWT issuer/secret validation và explicit trusted-proxy policy.
- Guest order access token qua header; edge log không ghi query string/referrer.
- Redis cache type allowlist và datasource normalization không hard-code credential trong bootstrap code.
- Correlation ID, metrics, CI, healthchecks.

**Exit criteria**: full service/frontend CI xanh; migration rehearsal trên DB sạch; rollback/runbook được review.

### Milestone 1 — Gateway / Edge (đã cutover cấu hình)

**Mục tiêu**: mọi traffic đi qua một edge ổn định trước khi service bị tách.

1. **Đã dựng** `services/gateway-service` bằng Spring Cloud Gateway WebFlux (route tĩnh cấu hình trong `application.yml`); test context + filter pass 6/6; CI có job Maven verify. `gateway/nginx.conf` chỉ còn tham chiếu lịch sử.
2. **Đã dựng** path/timeout/correlation ID/rate limit; CORS và policy production vẫn cần review theo môi trường.
3. **Đã chuyển** toàn bộ legacy `/api/**` và versioned `/api/<svc>/v1/**` tới service sở hữu; bỏ upstream monolith và mirror/shadow.
4. **Đã chặn** toàn bộ `/api/{catalog,identity,commerce,orders,payment,engagement}/v1/internal/**` bằng 404 ở edge; fallback `/api/**` không khớp route cũng 404.
5. **Đã có script** parity status/payload cho product collection/detail làm tham chiếu kiểm thử.
6. Compose chỉ publish Gateway; frontend và các service nội bộ không lộ trực tiếp.
7. Chưa có SLO baseline/rollback rehearsal staging và chưa chạy E2E Docker trong phiên này (Docker daemon tắt).

**Không làm**: thêm Eureka khi chưa cần.

**Rollback**: triển khai lại phiên bản release trước của từng service/Gateway (hoặc lịch sử Git) và khôi phục backup DB1/DB2 nếu cần.

**Exit criteria**: 100% traffic qua Gateway; không có contract drift; SLO và dashboard đã baseline.

### Milestone 2 — Catalog (đã cutover)

**Scope**: `product`, `brand`, `manufacturer`, category, gallery, trending, stock read/write model.

1. **Đã làm** schema `catalog` (DB1), Flyway history riêng; runtime chỉ đọc/ghi schema Catalog.
2. **Đã làm** legacy `/api/products/**`, `/api/brands/**`, `/api/manufacturers/**` và contract versioned `/api/catalog/v1/**`. Catalog sở hữu ghi product + ảnh + brand + manufacturer + trending.
3. **Đã làm** backfill một lần và reconciliation; mutation ghi transactional outbox, relay publish `catalog.product.changed` khi `CATALOG_PUBLISHER_ENABLED=true`; consumer legacy `CATALOG_MESSAGING_ENABLED` giữ opt-in cho giai đoạn quá độ.
4. **Đã làm** HTTP contract parity local và test suite Catalog 31/31.
5. **Đã làm** HTTP internal review-stats cho Engagement; write review-stats chỉ cập nhật DB, chưa phát lại `catalog.product.changed`.
6. **Đã làm** Clean Architecture + ArchUnit boundary test; không import entity/service khác.

**Rollback**: triển khai lại phiên bản Catalog trước và đồng bộ ngược dữ liệu từ schema `catalog` nếu cần; event DLQ và `event_conflicts` được đối soát trước khi mở lại traffic.

**Exit criteria**: độ trễ/error không xấu hơn baseline; reconciliation 100%; duplicate idempotency, conflict audit và DLQ routing đã kiểm thử; rollback đã rehearsal.

### Milestone 3 — Identity (đã cutover)

**Scope**: customer, staff/admin identity, roles, token issuer.

0. **Đã làm** `services/identity-service`: schema `identity` (DB1), Flyway history riêng, bảng `internal_users`/`customers`, backfill một lần từ `public.users`/`public.customers` giữ nguyên ID; phục vụ legacy `/api/auth/**` (login/register/logout), `/api/users/**` (me, by-id, by-email, employee CRUD/status), `/api/users/me/addresses/**`, `/api/settings/**` và versioned `/api/identity/v1/**`; phát JWT cùng `JWT_SECRET`/`JWT_ISSUER`, cộng điểm tự cập nhật hạng thành viên; Gateway route đầy đủ; ArchUnit.
1. Tạo schema `identity` và sync customer read-only.
2. Dùng asymmetric key/JWKS để Gateway xác thực; service verify issuer/audience.
3. Chuyển login/refresh/role sang Identity.
4. Các service chỉ dùng claim đã xác thực, không đọc bảng user của service khác để quyết định quyền.
5. Revoke/rotate key có quy trình và audit.

**Rollback**: triển khai lại phiên bản Identity trước; giữ token TTL ngắn để thu hồi dần.

**Exit criteria**: không có dữ liệu nhận diện ghi kép; audit truy cập đầy đủ; incident revoke được test.

### Milestone 4 — Promotion / Cart (đã cutover)

**Scope**: voucher, promotion, cart ownership, merge guest/customer.

0. **Đã làm** `services/commerce-service`: schema `commerce` (DB1: carts, cart_items, vouchers, voucher_redemptions, product_snapshots), Flyway history riêng, backfill một lần giữ nguyên ID, Clean Architecture + ArchUnit; phục vụ legacy `/api/cart/**`, `/api/vouchers/**` và versioned `/api/commerce/v1/cart/**`, `/api/commerce/v1/vouchers/**`; internal `/api/commerce/v1/internal/redemptions/{reserve,/{orderId}/used,/{orderId}/release}` bảo vệ bằng `X-Internal-Token`; Gateway route đầy đủ và chặn internal ra edge.
1. Tạo schema `commerce` — đã làm.
2. Voucher reservation chuyển sang service Promotion với idempotent reservation token — đã có reservation `RESERVED→USED/RELEASED` qua HTTP nội bộ; cần idempotency token/tracing khi cutover.
3. Cart dùng owner key do Gateway/Identity cung cấp; không nhận owner ID tùy ý từ browser - giữ semantics JWT customer hoặc cookie guest HttpOnly.
4. Guest cookie và customer merge được giữ nguyên semantics - đã port và có unit test.
5. **Đã làm** Cart service dùng `commerce.product_snapshots` (không đọc DB Catalog); backfill một lần + consumer RabbitMQ `catalog.product.changed` (queue riêng `commerce.product-events.v1`, opt-in) để sync liên tục trước cutover.

**Rollback**: triển khai lại phiên bản Commerce trước; reservation TTL ngắn để tự expire.

**Exit criteria**: không mất voucher reservation; cart merge không nhân đôi item; ownership tests xanh ở edge và service.

### Milestone 5 — Order + Payment Saga (đã cutover)

**Scope**: checkout, order, stock hold/release, VNPay, refund.

Đây là milestone rủi ro cao nhất; đã hoàn tất cutover sang 2 service riêng.

**Đã cutover**:
- `services/order-service`: schema `orders` (DB2: orders, order_items, inventory_snapshots, outbox_events), Flyway history riêng, backfill một lần giữ nguyên ID; phục vụ legacy `/api/orders/**` và versioned `/api/orders/v1/orders/**` với `Idempotency-Key` + advisory lock + request hash, guest cookie/signed access token, my-orders/detail/status patch/delete, state machine + compensation tồn kho/voucher, scheduler hết hạn opt-in + outbox `payment.expired`; gọi Commerce/Catalog qua `COMMERCE_BASE_URL`/`CATALOG_BASE_URL` + `X-Internal-Token`.
- `services/payment-service`: schema `payment` (DB2: payment_transactions, payment_webhook_events, payment_transaction_events, payment_refund_requests, outbox_events), read/ops ADMIN `/api/payment/v1/{transactions,webhooks,refunds}/**`; phục vụ legacy `/api/payment/vnpay/{create-payment,callback,ipn}` (tương thích `/vnpay-ipn`) và versioned `/api/payment/v1/vnpay/**`, gọi Order qua HTTP internal (`payment-view`, `payment-capture`) bằng `X-Internal-Token`, không đọc DB chung.
- Order/Engagement: consumer `catalog.product.changed` (queue riêng, opt-in) đồng bộ `orders.inventory_snapshots` (giữ local stock reservation) và `engagement.product_snapshots`; Order có internal endpoint `/purchases`, `/orders/{id}/contains` cho Engagement và `/payment-view`, `/payment-capture` cho Payment; Catalog có internal endpoint `POST /api/catalog/v1/internal/products/{id}/review-stats` cho Engagement.
- Khoảng trống còn lại: outbox publisher RabbitMQ cho Payment/Order thay vì chỉ ghi bảng outbox; refund provider adapter VNPay; customer snapshot event từ Identity (hiện on-demand cache); chaos test và rollback rehearsal.

```mermaid
sequenceDiagram
    participant C as Customer
    participant O as Order Service
    participant P as Promotion
    participant K as Catalog/Inventory
    participant Pay as Payment Service
    participant B as RabbitMQ

    C->>O: Checkout + Idempotency-Key
    O->>P: Reserve voucher (idempotent)
    O->>K: Reserve inventory (idempotent)
    O->>B: OrderCreated + outbox
    O->>Pay: Create payment session
    Pay->>B: PaymentSucceeded + outbox
    B->>O: PaymentSucceeded (inbox)
    O->>P: Commit voucher
    O->>K: Commit inventory
    O->>B: OrderConfirmed
```

Các quy tắc bắt buộc:

- `Idempotency-Key`, request hash và unique constraint ở Order/Payment. Checkout key phải gắn với customer hoặc guest cart session.
- Outbox ghi trong cùng transaction với state change.
- Consumer có inbox dedup theo `provider + eventId`. Cùng event key nhưng semantic payload khác phải conflict.
- Payment success là monotonic; không downgrade trạng thái đã capture.
- Capture và timeout cùng tranh order row lock. Payment deadline là nguồn authoritative cho expiry.
- Provider capture time quyết định capture đến trước hay sau deadline; callback đến muộn tạo `REFUND_REQUIRED`.
- Timeout/cancel phải release inventory và voucher đúng một lần; từng order item giữ kết quả compensation.
- Một order chỉ nhận một capture làm thanh toán chính. Capture thừa tạo refund work item riêng theo transaction.
- Payment failure của một attempt không hủy order vì các attempt khác còn hợp lệ.
- Refund work item có audit và unique theo payment transaction; chỉ provider adapter mới chuyển `COMPLETED`.
- Payment-critical outbox event retry vô hạn. Event `FAILED` chỉ requeue qua admin endpoint có audit.
- Lock ordering bắt buộc: luồng chạm order sẽ khóa order → payment transaction → refund advisory; luồng refund trực tiếp bỏ qua order nhưng vẫn khóa transaction trước advisory. Product rows luôn được khóa theo ID tăng dần.

**Rollback**:

1. Dừng consumer mới.
2. Triển khai lại phiên bản Order/Payment trước nếu cần rollback.
3. Giữ event/outbox để replay sau khi sửa; không xóa ledger/inbox.
4. Reconcile order/inventory/voucher/payment trước khi mở lại traffic.

**Exit criteria**: chaos test webhook trùng/đảo thứ tự; no double stock/voucher; refund queue có runbook; cutover/rollback rehearsal thành công.

## 5. Sau Milestone 5 — Warranty / Engagement (đã cutover)

Warranty, notification và engagement đã được chuyển sang service riêng sau khi Order/Payment Saga dựng xong:

- **Đã dựng** `services/engagement-service`: schema `engagement` (DB2, product_serials, warranties, warranty_claims, warranty_repair_events, notifications, reviews, wishlists + snapshot product/customer), Flyway history riêng, backfill một lần giữ nguyên ID, Clean Architecture + ArchUnit; phục vụ legacy `/api/warranty/**`, `/api/notifications/**`, `/api/products/{id}/reviews/**`, `/api/reviews/**`, `/api/wishlist/**` và versioned `/api/engagement/v1/**`; consumer `catalog.product.changed` (opt-in) sync product snapshot; gọi Identity (customer/points), Order (purchase verification), Catalog (review stats) qua internal HTTP.
- Warranty/serial lookup là bounded context read-heavy, candidate tốt cho bước sau.
- Notification là consumer event-driven, không nằm trong transaction thanh toán — hiện mới là read/update inbox, chưa có consumer phát thông báo.
- Dữ liệu engagement không trở thành nguồn quyết định tồn kho/thanh toán.
- Đã có consumer product snapshot qua RabbitMQ; customer snapshot được refresh on-demand qua Identity internal API. Còn lại: phát notification qua outbox/event và customer event sync liên tục.

## 6. Contract và event versioning

- HTTP path có version khi breaking change: `/api/v2/...`.
- Event envelope:

```json
{
  "eventId": "uuid",
  "eventType": "payment.succeeded",
  "eventVersion": 1,
  "occurredAt": "2026-12-16T00:00:00Z",
  "aggregateType": "Order",
  "aggregateId": "42",
  "correlationId": "uuid",
  "payload": {}
}
```

- Consumer chỉ chấp nhận version được hỗ trợ; producer có thể publish version mới song song.
- `eventId` là idempotency key của inbox. `correlationId` phục vụ tracing, không thay thế idempotency key.
- Payload không chứa secret/PII không cần thiết.

## 7. Observability bắt buộc

Mỗi service phải có:

- Health/readiness riêng và dependency health không làm lỗi cục bộ thành DOWN toàn cục.
- `correlationId` xuyên HTTP/event.
- Metrics: request rate/error/latency, outbox lag, inbox duplicate/failure, saga age, inventory hold expiry, refund backlog, reconciliation candidate count.
- Alert theo SLO, không theo log noise.
- Structured log và audit cho state transition tài chính.
- Dead-letter recovery ghi actor, reason, timestamp vào bảng audit append-only; không sửa ledger tài chính trực tiếp.
- Forwarded-header chỉ được tin sau khi RemoteIpValve xác nhận proxy hop đáng tin; không có fallback sang raw header.
- Edge access log không ghi query string/referrer để guest access token không bị lọt qua log; cache payload chỉ deserialize type trong allowlist.

## 8. Definition of Done cho mọi milestone

- [ ] Contract test và consumer/provider compatibility test.
- [ ] Migration rehearsal trên DB copy và backup/restore verified.
- [ ] Reconciliation report khớp dữ liệu.
- [ ] Load/chaos test cho timeout, duplicate và partial failure.
- [ ] Dashboard + alert + runbook.
- [ ] Rollback rehearsal có timestamp và owner.
- [ ] Không còn dual-write không kiểm soát.
- [ ] Ownership schema/repository rõ ràng; không import entity chéo module.

## 9. Khoảng trống vận hành hiện tại

- Provider refund adapter chưa có. Refund work item giữ trạng thái `PENDING`; operator chưa thể đánh dấu `COMPLETED` nếu chưa đối soát bằng chứng từ VNPay.
- Credential VNPay cũ còn trong Git history. Rotate tại provider trước khi triển khai; rewrite history cần phê duyệt riêng.
- Docker daemon không chạy trong phiên cutover: chưa chạy `docker compose up --build` và chưa có E2E frontend → Spring Cloud Gateway → service → DB1/DB2. Trước khi triển khai phải chạy các bước này, đồng thời xác nhận Prometheus scrape đủ 7 service `UP` và Grafana dashboard/alert hoạt động.
- Chưa có stress/chaos test PostgreSQL dài hạn cho nhiều callback, refund và checkout đồng thời. Unit test và rà lock ordering giảm rủi ro nhưng không thay thế bằng chứng concurrency trên môi trường gần production.
- Spring Cloud Gateway đã route 100% legacy + versioned path tới microservices; chưa có SLO baseline hoặc rollback rehearsal production. Rollback dựa vào phiên bản release trước của từng service, backup DB1/DB2 và lịch sử Git. Rate limit in-memory phù hợp single-replica; cần Redis/ingress limiter nếu scale ngang.
- Catalog đã là write owner; outbox relay publish `catalog.product.changed` nhưng review-stats internal chỉ cập nhật DB (chưa phát lại event), Order/Payment outbox chưa có relay RabbitMQ, notification producer của Engagement chưa triển khai, customer snapshot Identity đồng bộ on-demand thay vì event liên tục.

## 10. Nguồn ảo chụp kiến trúc

```text
techzone-computer/
├── Frontend/                   # React client
├── Database/
│   ├── DB1/                    # init.sql + migrations + seed (identity, catalog, commerce)
│   ├── DB2/                    # init.sql + migrations + seed (orders, payment, engagement)
│   ├── migrations/ seed/       # SQL legacy monolith (tham chiếu/backfill)
│   ├── scripts/backfill-service-databases.ps1
│   └── init/01-service-databases.sql  # wrapper tương thích
├── services/
│   ├── catalog-service/        # Catalog: product/brand/manufacturer/gallery (schema catalog, DB1)
│   ├── identity-service/       # Identity: auth/users/addresses/settings (schema identity, DB1)
│   ├── commerce-service/       # Promotion + Cart (schema commerce, DB1)
│   ├── order-service/          # Order checkout/lifecycle (schema orders, DB2)
│   ├── payment-service/        # Payment ledger/refund/VNPay (schema payment, DB2)
│   ├── engagement-service/     # Warranty/RMA + Review + Wishlist + Notification (schema engagement, DB2)
│   └── gateway-service/        # Spring Cloud Gateway WebFlux edge (:8088 public)
├── monitoring/
│   ├── prometheus/             # scrape config + alert rules
│   └── grafana/                # provisioning datasource + dashboard
├── gateway/nginx.conf          # cấu hình Nginx cũ, chỉ còn tham chiếu
├── docker-compose.yml          # postgres (DB1/DB2) + minio + rabbitmq + 6 service + frontend + gateway-service + prometheus + grafana
└── MICROSERVICES_ARCHITECTURE.md
```

Không tạo 7 service rỗng. Mỗi service mới chỉ được tạo khi milestone tương ứng có contract, dữ liệu, SLO, vận hành và rollback cụ thể.
