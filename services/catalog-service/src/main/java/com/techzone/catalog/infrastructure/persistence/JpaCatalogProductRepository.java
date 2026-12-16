package com.techzone.catalog.infrastructure.persistence;

import com.techzone.catalog.domain.model.CatalogProduct;
import com.techzone.catalog.domain.repository.CatalogProductRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Component
public class JpaCatalogProductRepository implements CatalogProductRepository {

    private final CatalogProductJpaRepository jpaRepository;

    public JpaCatalogProductRepository(CatalogProductJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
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
