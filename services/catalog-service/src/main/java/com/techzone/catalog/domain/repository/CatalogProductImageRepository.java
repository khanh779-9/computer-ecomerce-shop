package com.techzone.catalog.domain.repository;

import com.techzone.catalog.domain.model.CatalogProductImage;
import com.techzone.catalog.domain.model.UploadedCatalogImage;

import java.util.List;
import java.util.Optional;

/** Gallery image persistence and primary-image synchronization port. */
public interface CatalogProductImageRepository {

    List<CatalogProductImage> findByProductId(Long productId);

    Optional<CatalogProductImage> addImage(
            Long productId,
            UploadedCatalogImage uploaded,
            String altText
    );

    Optional<CatalogProductImage> setPrimary(Long productId, Long imageId);

    boolean delete(Long productId, Long imageId);
}
