# Kiến trúc chuyển đổi Microservices theo Strangler Fig

> Tài liệu này mô tả lộ trình **từ modular monolith hiện tại** sang microservices. Mục tiêu là giảm rủi ro bằng route/contract/saga từng bước, không viết lại toàn bộ hệ thống.

## 1. Nguyên tắc bất di bất dịch

1. **Strangler Fig**: route từng nhóm endpoint sang service mới; monolith vẫn là fallback.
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
| Correlation/metrics | Hoàn tất | `X-Correlation-ID`, Actuator/Prometheus |
| JWT trust boundary | Hoàn tất | secret bắt buộc, issuer validation, production fail-fast |
| Trusted-proxy policy | Hoàn tất | exact proxy regex; không fallback raw forwarding header |
| Guest order access | Hoàn tất | signed token qua `X-Order-Access-Token`; query chỉ là compatibility fallback |
| Cache deserialization | Hoàn tất | Redis type allowlist, không dùng laissez-faire/default typing toàn phạm vi |
| Edge Gateway | Cấu hình xong, chưa staging cutover | `gateway/nginx.conf`, route tĩnh; `nginx -t` pass; Compose chỉ publish edge |
| Catalog candidate | Đã dựng, chưa cutover | `services/catalog-service`, Clean Architecture + ArchUnit, schema `catalog`, contract versioned |
| Catalog backfill/reconciliation | Đã dựng, cần live sync | V1–V2, sync/reconciliation SQL; clean DB + local đều 36/36 active, 0 mismatch |
| Catalog contract parity | Pass local | products/categories/bestsellers/latest/detail cùng status/payload |
| CI | Cấu hình xong | Backend/Catalog Maven verify + Vitest + frontend build + nginx config + catalog-live-sync job |
| Catalog live-sync | Đã dựng, CI kiểm thử | outbox → RabbitMQ confirm → inbox/projection; duplicate, conflict, DLQ; opt-in `CATALOG_*_ENABLED` |
| Rabbit cross-service publish | Chưa bật production | broker đã chuẩn bị; bật khi tách Order/Payment |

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
  ├── PostgreSQL schema/database ownership theo service
  ├── Redis dùng chung ban đầu, cache namespace theo service
  ├── RabbitMQ: topic exchange + inbox/outbox
  └── Object storage/MinIO
```

### Lộ trình ownership dữ liệu

Trước khi tách database, service mới dùng schema riêng trên cùng PostgreSQL instance:

```text
identity
catalog
commerce
payment
engagement
```

Sau khi service đã ổn định và có traffic/SLO riêng, mới cân nhắc database riêng. Việc dùng chung schema giúp giảm chi phí vận hành nhưng vẫn giữ ranh giới dữ liệu và tránh truy cập chéo bằng JPA.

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

**Exit criteria**: full backend/frontend CI xanh; migration rehearsal trên DB sạch; rollback/runbook được review.

### Milestone 1 — Gateway / Edge (đang triển khai, chưa production cutover)

**Mục tiêu**: mọi traffic đi qua một edge ổn định trước khi service bị tách.

1. **Đã dựng** `gateway/nginx.conf`; config pass `nginx -t`, CI có validation bằng image Nginx cố định.
2. **Đã dựng** path/timeout/correlation ID/rate limit; CORS và policy production vẫn cần review theo môi trường.
3. **Đã dựng** route versioned `/api/catalog/**`; user traffic `/api/products/**` vẫn trả monolith.
4. **Đã có script** parity status/payload cho product collection/detail; cần gắn vào staging telemetry.
5. **Đã cấu hình** mirror read-only cho products/categories/bestsellers/latest; lỗi mirror không ảnh hưởng user response.
6. **Đã tách availability**: Gateway không phụ thuộc health Catalog để khởi động.
7. Chưa chuyển 100% production traffic qua edge và chưa lấy SLO baseline/rollback rehearsal staging.

**Không làm**: chuyển toàn bộ route cùng lúc; thêm Eureka khi chưa cần.

**Rollback**: đổi route về monolith trong vài phút.

**Exit criteria**: 100% traffic qua Gateway; không có contract drift; SLO và dashboard đã baseline.

### Milestone 2 — Catalog (candidate read-only đã dựng, chưa cutover)

**Scope**: `product`, `brand`, `manufacturer`, category, stock read model.

1. **Đã làm** schema `catalog`, Flyway history riêng và runtime chỉ đọc schema của Catalog.
2. **Đã làm** contract versioned `/api/catalog/v1/**`; product cache chưa chuyển.
3. **Đã làm** backfill một lần, operator sync advisory-lock và reconciliation field-level; live event sync đã dựng (outbox → RabbitMQ → inbox/projection), CI chạy job kiểm thử với RabbitMQ container, mặc định tắt (`CATALOG_*_ENABLED=false`), chỉ bật opt-in.
4. **Đã làm** HTTP contract parity local; Gateway mirror collection read-only, chưa có canary percentage.
5. **Giữ nguyên** inventory write ở monolith cho tới khi có reservation protocol.
6. **Đã làm** Clean Architecture + ArchUnit boundary test; không import entity/service khác.
7. Cutover chỉ được bắt đầu sau khi có live sync, staging shadow telemetry, reconciliation liên tục và rollback rehearsal.

**Rollback**: route catalog reads về monolith; Catalog service có thể dừng mà không mất dữ liệu ghi. Event DLQ và `event_conflicts` được đối soát trước khi mở lại traffic.

**Exit criteria**: độ trễ/error không xấu hơn baseline; reconciliation 100%; duplicate idempotency, conflict audit và DLQ routing đã kiểm thử; rollback đã rehearsal.

### Milestone 3 — Identity

**Scope**: customer, staff/admin identity, roles, token issuer.

1. Tạo schema `identity` và sync customer read-only.
2. Dùng asymmetric key/JWKS để Gateway xác thực; service verify issuer/audience.
3. Chuyển login/refresh/role sang Identity.
4. Monolith chỉ dùng claim đã xác thực, không đọc bảng user cũ để quyết định quyền.
5. Revoke/rotate key có quy trình và audit.

**Rollback**: quay về issuer cũ; giữ token TTL ngắn để thu hồi dần.

**Exit criteria**: không có dữ liệu nhận diện ghi kép; audit truy cập đầy đủ; incident revoke được test.

### Milestone 4 — Promotion / Cart

**Scope**: voucher, promotion, cart ownership, merge guest/customer.

1. Tạo schema `commerce`.
2. Voucher reservation chuyển sang service Promotion với idempotent reservation token.
3. Cart dùng owner key do Gateway/Identity cung cấp; không nhận owner ID tùy ý từ browser.
4. Guest cookie và customer merge được giữ nguyên semantics.
5. Cart service gọi Catalog bằng contract chỉ-đọc; không dùng JPA entity của Catalog.

**Rollback**: route cart/promotion về monolith; reservation TTL ngắn để tự expire.

**Exit criteria**: không mất voucher reservation; cart merge không nhân đôi item; ownership tests xanh ở edge và service.

### Milestone 5 — Order + Payment Saga

**Scope**: checkout, order, stock hold/release, VNPay, refund.

Đây là milestone rủi ro cao nhất; chỉ bắt đầu khi các milestone trước đã ổn định.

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
2. Route checkout/payment về monolith.
3. Giữ event/outbox để replay sau khi sửa; không xóa ledger/inbox.
4. Reconcile order/inventory/voucher/payment trước khi mở lại traffic.

**Exit criteria**: chaos test webhook trùng/đảo thứ tự; no double stock/voucher; refund queue có runbook; cutover/rollback rehearsal thành công.

## 5. Sau Milestone 5 — Warranty / Engagement

Warranty, notification và engagement chỉ được tách sau khi Order/Payment Saga đã ổn định:

- Warranty/serial lookup là bounded context read-heavy, candidate tốt cho bước sau.
- Notification là consumer event-driven, không nằm trong transaction thanh toán.
- Dữ liệu engagement không trở thành nguồn quyết định tồn kho/thanh toán.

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
- Host kiểm thử không có Nginx binary. CI/deploy phải chạy `nginx -t` trước khi đổi traffic.
- Chưa có stress/chaos test PostgreSQL dài hạn cho nhiều callback, refund và checkout đồng thời. Unit test và rà lock ordering giảm rủi ro nhưng không thay thế bằng chứng concurrency trên môi trường gần production.
- Gateway edge đã có cấu hình, `nginx -t` pass và Compose route; chưa có bằng chứng 100% production traffic qua edge, SLO baseline hoặc rollback rehearsal production.
- Catalog candidate đã có data/HTTP parity local và shadow config, nhưng chưa có canary, staging telemetry hoặc rollback rehearsal; user traffic vẫn phải lấy từ monolith. Live-sync outbox/inbox đã dựng và CI có job kiểm thử, nhưng chỉ bật khi operator opt-in và đã xem xét runbook DLQ/reconciliation/rollback.

## 10. Nguồn ảo chụp kiến trúc

```text
techzone-computer/
├── Backend/                    # modular monolith strangler + write source
├── Frontend/                   # React client
├── services/
│   └── catalog-service/        # read-only Catalog candidate (Clean Architecture)
├── gateway/nginx.conf          # edge / reverse proxy candidate
├── docker-compose.yml          # infra + optional full demo
└── MICROSERVICES_ARCHITECTURE.md
```

Không tạo sẵn 7 service rỗng. Mỗi service mới chỉ được tạo khi milestone tương ứng có contract, dữ liệu, SLO, vận hành và rollback cụ thể.
