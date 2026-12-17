# TechZone Catalog Service

Service **Catalog** đã cutover, sở hữu product/brand/manufacturer/gallery/trending và transactional outbox trong schema `catalog` (DB1 `techzone_db1`). Không đọc/ghi schema của service khác lúc runtime.

## Clean Architecture

```text
interfaces       HTTP controller, DTO, error mapping, correlation ID
    ↓
application     use cases / orchestration; không phụ thuộc Spring/JPA
    ↓
domain          model + repository port; không phụ thuộc framework
    ↑
infrastructure  adapter, MinIO storage, outbox relay, security, migration
```

`CatalogArchitectureTest` dùng ArchUnit để chặn dependency sai chiều.

## API

- Legacy (frontend qua Gateway): `GET/POST/PUT/PATCH/DELETE /api/products/**` (gồm categories, bestsellers, latest, trending-searches, ảnh sản phẩm), `/api/brands/**`, `/api/manufacturers/**`.
- Versioned: `GET /api/catalog/v1/products?search=&category=`, `/{id}`, `/categories`, `/bestsellers`, `/latest`.
- Internal (chặn ở Gateway): `POST /api/catalog/v1/internal/products/{id}/review-stats` với `X-Internal-Token`.
- Health: `GET /actuator/health/readiness`, metrics `GET /actuator/prometheus`.

## Chạy local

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

## Migration, storage và events

- Flyway history riêng: `catalog.catalog_flyway_schema_history`; `V1` read model gốc, `V2` backfill một lần từ `public.products` (nếu có), `V3` inbox/projection/audit, `V4` ownership đầy đủ + gallery/brand/manufacturer/trending + outbox.
- Ảnh sản phẩm lưu MinIO (`MINIO_ENDPOINT`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`, `MINIO_BUCKET`).
- Mutation ghi product + outbox trong cùng transaction; relay publish `catalog.product.changed` ra RabbitMQ khi `CATALOG_PUBLISHER_ENABLED=true`. Consumer legacy (`CATALOG_MESSAGING_ENABLED`, mặc định tắt) chỉ dùng khi nhận event từ nguồn cũ.
- `scripts/catalog-reconciliation.sql` là báo cáo đối soát dữ liệu chuyển tiếp.

## Ghi chú

- Review-stats internal chỉ cập nhật DB, chưa phát lại `catalog.product.changed`.
- Test local: **31/31** pass trên DB1 bằng role `catalog_svc`.
