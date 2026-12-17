package com.techzone.catalog.infrastructure.persistence;

import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

interface CatalogProductJpaRepository
        extends JpaRepository<CatalogProductEntity, Long>,
        JpaSpecificationExecutor<CatalogProductEntity> {

    Optional<CatalogProductEntity> findByIdAndActiveTrue(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM CatalogProductEntity p WHERE p.id = :id")
    Optional<CatalogProductEntity> findByIdWithLock(@Param("id") Long id);

    @Query("""
            SELECT DISTINCT p.category FROM CatalogProductEntity p
             WHERE p.active = true
               AND p.category IS NOT NULL
               AND p.category <> ''
             ORDER BY p.category ASC
            """)
    List<String> findDistinctActiveCategories();

    List<CatalogProductEntity> findByActiveTrueOrderBySoldDesc(Pageable pageable);

    List<CatalogProductEntity> findByActiveTrueOrderByCreatedAtDesc(Pageable pageable);
}
