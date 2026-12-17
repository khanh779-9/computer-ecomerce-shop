package com.techzone.catalog.infrastructure.persistence;

import com.techzone.catalog.domain.model.CatalogProductImage;
import com.techzone.catalog.domain.model.UploadedCatalogImage;
import com.techzone.catalog.domain.repository.CatalogProductImageRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Component
public class JdbcCatalogProductImageRepository implements CatalogProductImageRepository {

    private static final String COLUMNS =
            "id, product_id, image_url, object_key, alt_text, sort_order, is_primary, created_at";

    private final JdbcTemplate jdbcTemplate;
    private final CatalogProductJpaRepository productJpaRepository;
    private final CatalogEventOutboxWriter outboxWriter;

    public JdbcCatalogProductImageRepository(
            JdbcTemplate jdbcTemplate,
            CatalogProductJpaRepository productJpaRepository,
            CatalogEventOutboxWriter outboxWriter
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.productJpaRepository = productJpaRepository;
        this.outboxWriter = outboxWriter;
    }

    @Override
    public List<CatalogProductImage> findByProductId(Long productId) {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM catalog.product_images "
                        + "WHERE product_id = ? ORDER BY sort_order ASC, id ASC",
                (rs, rowNum) -> map(rs),
                productId);
    }

    @Override
    @Transactional
    public Optional<CatalogProductImage> addImage(
            Long productId,
            UploadedCatalogImage uploaded,
            String altText
    ) {
        Optional<CatalogProductEntity> locked = productJpaRepository.findByIdWithLock(productId);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        CatalogProductEntity product = locked.get();
        long count = countByProduct(productId);
        boolean primary = count == 0;
        String resolvedAlt = altText != null && !altText.isBlank() ? altText : product.getName();
        int sortOrder = (int) count;

        CatalogProductImage image = jdbcTemplate.queryForObject("""
                INSERT INTO catalog.product_images (
                    product_id, image_url, object_key, alt_text, sort_order, is_primary, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, now())
                RETURNING id, product_id, image_url, object_key, alt_text, sort_order, is_primary, created_at
                """,
                (rs, rowNum) -> map(rs),
                productId,
                uploaded.url(),
                uploaded.objectName(),
                resolvedAlt,
                sortOrder,
                primary);

        if (primary) {
            product.setImageUrl(uploaded.url());
            advance(product, Instant.now());
            outboxWriter.enqueueProduct(product, "IMAGE_CHANGED");
            productJpaRepository.save(product);
        }
        return Optional.ofNullable(image);
    }

    @Override
    @Transactional
    public Optional<CatalogProductImage> setPrimary(Long productId, Long imageId) {
        Optional<CatalogProductImage> found = findByIdAndProduct(productId, imageId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Optional<CatalogProductEntity> locked = productJpaRepository.findByIdWithLock(productId);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        CatalogProductImage image = found.get();
        jdbcTemplate.update(
                "UPDATE catalog.product_images SET is_primary = (id = ?) WHERE product_id = ?",
                imageId,
                productId);

        CatalogProductEntity product = locked.get();
        product.setImageUrl(image.url());
        advance(product, Instant.now());
        outboxWriter.enqueueProduct(product, "IMAGE_CHANGED");
        productJpaRepository.save(product);
        return Optional.of(new CatalogProductImage(
                image.id(),
                image.productId(),
                image.url(),
                image.objectKey(),
                image.altText(),
                image.sortOrder(),
                true,
                image.createdAt()));
    }

    @Override
    @Transactional
    public boolean delete(Long productId, Long imageId) {
        Optional<CatalogProductImage> found = findByIdAndProduct(productId, imageId);
        if (found.isEmpty()) {
            return false;
        }
        boolean wasPrimary = Boolean.TRUE.equals(found.get().isPrimary());
        jdbcTemplate.update(
                "DELETE FROM catalog.product_images WHERE id = ? AND product_id = ?",
                imageId,
                productId);

        if (wasPrimary) {
            Optional<CatalogProductImage> next = findFirst(productId);
            if (next.isPresent()) {
                jdbcTemplate.update(
                        "UPDATE catalog.product_images SET is_primary = true WHERE id = ?",
                        next.get().id());
            }
            Optional<CatalogProductEntity> locked = productJpaRepository.findByIdWithLock(productId);
            if (locked.isPresent()) {
                CatalogProductEntity product = locked.get();
                product.setImageUrl(next.map(CatalogProductImage::url).orElse(null));
                advance(product, Instant.now());
                outboxWriter.enqueueProduct(product, "IMAGE_CHANGED");
                productJpaRepository.save(product);
            }
        }
        return true;
    }

    /** Mirrors the monolith behavior of keeping products.image_url as primary gallery image. */
    public void syncPrimaryFromProduct(CatalogProductEntity product) {
        String imageUrl = product.getImageUrl();
        if (imageUrl == null || imageUrl.isBlank()) {
            return;
        }
        Optional<CatalogProductImage> existing = findFirst(product.getId());
        if (existing.isPresent() && imageUrl.equals(existing.get().url())) {
            return;
        }
        if (existing.isPresent()) {
            jdbcTemplate.update(
                    "UPDATE catalog.product_images SET is_primary = false WHERE id = ?",
                    existing.get().id());
        }
        long count = countByProduct(product.getId());
        jdbcTemplate.update("""
                INSERT INTO catalog.product_images (
                    product_id, image_url, object_key, alt_text, sort_order, is_primary, created_at
                ) VALUES (?, ?, ?, ?, ?, true, now())
                """,
                product.getId(),
                imageUrl,
                extractObjectKey(imageUrl),
                product.getName(),
                (int) count);
    }

    private Optional<CatalogProductImage> findByIdAndProduct(Long productId, Long imageId) {
        List<CatalogProductImage> rows = jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM catalog.product_images "
                        + "WHERE id = ? AND product_id = ?",
                (rs, rowNum) -> map(rs),
                imageId,
                productId);
        return rows.stream().findFirst();
    }

    private Optional<CatalogProductImage> findFirst(Long productId) {
        List<CatalogProductImage> rows = jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM catalog.product_images "
                        + "WHERE product_id = ? "
                        + "ORDER BY is_primary DESC, sort_order ASC, id ASC LIMIT 1",
                (rs, rowNum) -> map(rs),
                productId);
        return rows.stream().findFirst();
    }

    private long countByProduct(Long productId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM catalog.product_images WHERE product_id = ?",
                Long.class,
                productId);
        return count == null ? 0L : count;
    }

    private String extractObjectKey(String url) {
        if (url == null) {
            return null;
        }
        int bucketIdx = url.indexOf("/products/");
        return bucketIdx >= 0 ? url.substring(bucketIdx + 1) : url;
    }

    private void advance(CatalogProductEntity entity, Instant now) {
        long current = entity.getCatalogVersion() == null ? 0L : entity.getCatalogVersion();
        long next = Math.addExact(current, 1L);
        entity.setCatalogVersion(next);
        entity.setSourceVersion(next);
        entity.setUpdatedAt(now);
        entity.setSourceUpdatedAt(now);
        entity.setSyncedAt(now);
    }

    private CatalogProductImage map(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.sql.Timestamp createdAt = rs.getTimestamp("created_at");
        return new CatalogProductImage(
                rs.getLong("id"),
                rs.getLong("product_id"),
                rs.getString("image_url"),
                rs.getString("object_key"),
                rs.getString("alt_text"),
                rs.getInt("sort_order"),
                rs.getBoolean("is_primary"),
                createdAt == null ? null : createdAt.toInstant());
    }
}
