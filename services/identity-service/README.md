# TechZone Identity Service

Service **Identity** đã cutover, sở hữu tài khoản, customer, employee, địa chỉ và settings trong schema `identity` (DB1 `techzone_db1`).

## Clean Architecture

```text
interfaces       HTTP controller, DTO, error mapping, correlation ID
    ↓
application     use case auth/profile/address/settings/employee; không phụ thuộc Spring/JPA
    ↓
domain          model + repository/port; không phụ thuộc framework
    ↑
infrastructure  JDBC adapter, BCrypt, JWT issuer/decoder, security, migration
```

`IdentityArchitectureTest` dùng ArchUnit để chặn dependency sai chiều.

## API

- Legacy (frontend qua Gateway): `POST /api/auth/login`, `/api/auth/register`, `GET /api/users/me`, `/{id}`, `/by-email`, employee CRUD/list/status `/api/users/**`, `/api/users/me/addresses/**`, `/api/settings/**`.
- Versioned: `/api/identity/v1/auth/{login,register}`, `/api/identity/v1/users/**`, `/api/identity/v1/addresses/**`, `/api/identity/v1/settings/**`.
- Internal (chặn ở Gateway): `/api/identity/v1/internal/customers/**` với `X-Internal-Token` (customer lookup, cộng điểm + tự cập nhật hạng).
- Health: `GET /actuator/health/readiness`, metrics `GET /actuator/prometheus`.

JWT dùng `JWT_SECRET` và `JWT_ISSUER` dùng chung giữa các service; claim `sub` = account id, `email`, `role`, `scope`, TTL 24 giờ.

## Chạy local

```powershell
cd services/identity-service
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/techzone_db1'
$env:DB_USERNAME='identity_svc'
$env:DB_PASSWORD='identity_local_password'
$env:JWT_SECRET='<random-secret-at-least-32-characters>'
$env:JWT_ISSUER='techzone-computer'
$env:INTERNAL_API_KEY='<internal-key>'
$env:SERVER_PORT='8082'
mvn.cmd spring-boot:run
```

## Migration và dữ liệu

- Flyway history riêng: `identity.identity_flyway_schema_history`; `V1` schema, `V2` backfill từ `public.users`/`public.customers`, `V3` profile tables, `V4` backfill profile.
- Runtime chỉ đọc/ghi schema `identity`.
- Test local: **34/34** pass trên DB1 bằng role `identity_svc`.
