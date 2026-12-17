package com.techzone.catalog.infrastructure.persistence;

import com.techzone.catalog.domain.model.CatalogProduct;
import com.techzone.catalog.domain.model.CatalogProductDraft;
import com.techzone.catalog.domain.repository.CatalogProductRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Component
public class JpaCatalogProductRepository implements CatalogProductRepository {

    private final CatalogProductJpaRepository jpaRepository;
    private final JdbcCatalogProductImageRepository imageRepository;
    private final CatalogEventOutboxWriter outboxWriter;

    public JpaCatalogProductRepository(
            CatalogProductJpaRepository jpaRepository,
            JdbcCatalogProductImageRepository imageRepository,
            CatalogEventOutboxWriter outboxWriter
    ) {
        this.jpaRepository = jpaRepository;
        this.imageRepository = imageRepository;
        this.outboxWriter = outboxWriter;
    }

    @Override
    public List<CatalogProduct> findActive(String search, String category) {
        Specification<CatalogProductEntity> specification = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isTrue(root.get("active")));
            if (search != null && !search.isBlank()) {
                predicates.add(cb.like(
                        cb.lower(root.get("name")),
                        "%" + search.toLowerCase(Locale.ROOT).trim() + "%"));
            }
            if (category != null && !category.isBlank()) {
                predicates.add(cb.equal(root.get("category"), category.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return jpaRepository.findAll(specification, Sort.by(Sort.Direction.ASC, "id"))
                .stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public Optional<CatalogProduct> findActiveById(Long id) {
        return jpaRepository.findByIdAndActiveTrue(id).map(this::toDomain);
    }

    @Override
    public Optional<CatalogProduct> findById(Long id) {
        return jpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public List<String> findActiveCategories() {
        return jpaRepository.findDistinctActiveCategories();
    }

    @Override
    public List<CatalogProduct> findBestSellers(int limit) {
        return jpaRepository.findByActiveTrueOrderBySoldDesc(PageRequest.of(0, limit))
                .stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public List<CatalogProduct> findLatest(int limit) {
        return jpaRepository.findByActiveTrueOrderByCreatedAtDesc(PageRequest.of(0, limit))
                .stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public Optional<CatalogProduct> updateReviewStats(Long productId, double rating, int reviewCount) {
        return jpaRepository.findByIdWithLock(productId)
                .map(entity -> {
                    entity.setRating(rating);
                    entity.setReviewCount(reviewCount);
                    entity.setUpdatedAt(Instant.now());
                    entity.setSyncedAt(Instant.now());
                    return toDomain(jpaRepository.save(entity));
                });
    }

    @Override
    @Transactional
    public CatalogProduct create(CatalogProductDraft draft) {
        Instant now = Instant.now();
        CatalogProductEntity entity = new CatalogProductEntity();
        entity.setSku(draft.sku());
        entity.setName(draft.name());
        entity.setBrand(draft.brand());
        entity.setCategory(draft.category());
        entity.setBrandId(draft.brandId());
        entity.setCategoryId(draft.categoryId());
        entity.setManufacturerId(draft.manufacturerId());
        entity.setPrice(draft.price());
        entity.setOldPrice(draft.oldPrice());
        entity.setRating(draft.rating() == null ? 5.0d : draft.rating());
        entity.setReviewCount(draft.reviewCount() == null ? 0 : draft.reviewCount());
        entity.setSold(draft.sold() == null ? 0 : draft.sold());
        entity.setStock(draft.stock() == null ? 10 : draft.stock());
        entity.setArt(draft.art());
        entity.setTint(draft.tint());
        entity.setImageUrl(draft.imageUrl());
        entity.setDescription(draft.description());
        entity.setSpecifications(draft.specifications() == null || draft.specifications().isBlank()
                ? "{}"
                : draft.specifications());
        entity.setWarrantyMonths(draft.warrantyMonths() == null ? 12 : draft.warrantyMonths());
        entity.setActive(draft.active() == null || draft.active());
        entity.setPublishedAt(draft.publishedAt());
        entity.setCatalogVersion(0L);
        entity.setSourceVersion(0L);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setSourceUpdatedAt(now);
        entity.setSyncedAt(now);

        CatalogProductEntity saved = jpaRepository.saveAndFlush(entity);
        advance(saved, now);
        imageRepository.syncPrimaryFromProduct(saved);
        outboxWriter.enqueueProduct(saved, "UPSERT");
        saved = jpaRepository.save(saved);
        return toDomain(saved);
    }

    @Override
    @Transactional
    public Optional<CatalogProduct> update(Long id, CatalogProductDraft draft) {
        Optional<CatalogProductEntity> locked = jpaRepository.findByIdWithLock(id);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        CatalogProductEntity entity = locked.get();
        entity.setSku(draft.sku());
        entity.setName(draft.name());
        entity.setBrand(draft.brand());
        entity.setCategory(draft.category());
        entity.setPrice(draft.price());
        entity.setOldPrice(draft.oldPrice());
        entity.setRating(draft.rating() == null ? 5.0d : draft.rating());
        entity.setReviewCount(draft.reviewCount() == null ? 0 : draft.reviewCount());
        entity.setSold(draft.sold() == null ? 0 : draft.sold());
        entity.setStock(draft.stock() == null ? 0 : draft.stock());
        entity.setArt(draft.art());
        entity.setTint(draft.tint());
        entity.setImageUrl(draft.imageUrl());
        entity.setDescription(draft.description());
        entity.setBrandId(draft.brandId());
        entity.setCategoryId(draft.categoryId());
        entity.setManufacturerId(draft.manufacturerId());
        entity.setSpecifications(draft.specifications() == null || draft.specifications().isBlank()
                ? "{}"
                : draft.specifications());
        entity.setWarrantyMonths(draft.warrantyMonths() == null ? 12 : draft.warrantyMonths());
        entity.setActive(draft.active() == null || draft.active());
        entity.setPublishedAt(draft.publishedAt());

        advance(entity, Instant.now());
        CatalogProductEntity saved = jpaRepository.save(entity);
        imageRepository.syncPrimaryFromProduct(saved);
        outboxWriter.enqueueProduct(saved, "UPSERT");
        saved = jpaRepository.save(saved);
        return Optional.of(toDomain(saved));
    }

    @Override
    @Transactional
    public Optional<CatalogProduct> deactivate(Long id) {
        Optional<CatalogProductEntity> locked = jpaRepository.findByIdWithLock(id);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        CatalogProductEntity entity = locked.get();
        entity.setActive(false);
        advance(entity, Instant.now());
        CatalogProductEntity saved = jpaRepository.save(entity);
        outboxWriter.enqueueProduct(saved, "DEACTIVATE");
        saved = jpaRepository.save(saved);
        return Optional.of(toDomain(saved));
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

    private CatalogProduct toDomain(CatalogProductEntity entity) {
        return new CatalogProduct(
                entity.getId(),
                entity.getSku(),
                entity.getName(),
                entity.getBrand(),
                entity.getCategory(),
                entity.getPrice(),
                entity.getOldPrice(),
                entity.getRating(),
                entity.getReviewCount(),
                entity.getSold(),
                entity.getStock(),
                entity.getArt(),
                entity.getTint(),
                entity.getImageUrl(),
                entity.getDescription(),
                entity.getCreatedAt(),
                entity.getBrandId(),
                entity.getCategoryId(),
                entity.getManufacturerId(),
                entity.getSpecifications(),
                entity.getWarrantyMonths(),
                Boolean.TRUE.equals(entity.getActive()),
                entity.getPublishedAt()
        );
    }
}
