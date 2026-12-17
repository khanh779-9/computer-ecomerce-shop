# TechZone Identity Service

Vertical slice thứ hai của chiến lược **Strangler Fig** (Milestone 3 bước đầu). Service này phục vụ **đăng nhập, đăng ký và đọc profile tài khoản** qua contract versioned, sử dụng schema PostgreSQL `identity` riêng.

> Trạng thái: **candidate đã dựng, chưa cutover traffic người dùng**. Frontend vẫn gọi `/api/auth/**` của monolith. Monolith vẫn là nguồn ghi tài khoản chính.

## Clean Architecture

```text
interfaces       HTTP controller, DTO, error mapping, correlation ID
    ↓
application     use case đăng nhập/đăng ký/profile; không phụ thuộc Spring/JPA
    ↓
domain          model + repository/port; không phụ thuộc framework
    ↑
infrastructure  JDBC adapter, BCrypt, JWT issuer/decoder, cấu hình, migration
```

`IdentityArchitectureTest` dùng ArchUnit để fail build nếu dependency rule bị vi phạm.

## API versioned

- `POST /api/identity/v1/auth/login` — body `{email, password}`, trả `{token, user}` giống monolith.
- `POST /api/identity/v1/auth/register` — body `{email, password, fullName, phone}`.
- `GET /api/identity/v1/users/me` — cần Bearer token; trả profile theo `scope` trong JWT.
- `GET /actuator/health/readiness`

JWT dùng cùng `JWT_SECRET` và `JWT_ISSUER` với monolith để token hai bên kiểm tra chéo được. Claim giữ nguyên: `sub` = account id, `email`, `role`, `scope` (`internal`/`external`), TTL 24 giờ.

## Chạy local

```powershell
cd services/identity-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_computer'
$env:DB_USERNAME='postgres'
$env:DB_PASSWORD='123'
$env:JWT_SECRET='<same-secret-as-monolith-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:SERVER_PORT='8082'
mvn.cmd spring-boot:run
```

## Migration và ownership

- Flyway history riêng: `identity.identity_flyway_schema_history`.
- `V1__create_identity_schema.sql` tạo `identity.internal_users` và `identity.customers`.
- `V2__backfill_identity_from_monolith.sql` backfill một lần từ `public.users` và `public.customers`, giữ nguyên ID để token cũ còn hiệu lực. Runtime không đọc schema `public`.

## Cutover gates còn lại

1. Đồng bộ ghi tài khoản (register/update/reward points) từ monolith sang Identity hoặc chuyển hẳn write ownership.
2. Chuyển frontend/gateway sang `/api/identity/v1/**`.
3. Chuyển key signing sang asymmetric/JWKS và thêm revoke/rotate (Milestone 3 đầy đủ).
4. Rollback rehearsal và audit truy cập.

## Gateway hiện tại

- `/api/identity/**` trỏ tới candidate (`identity-service:8082`).
- `/api/auth/**`, `/api/users/**` vẫn trả từ monolith. Chưa có traffic người dùng nào bị chuyển.
