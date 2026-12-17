package com.techzone.catalog.domain.repository;

import com.techzone.catalog.domain.model.CatalogManufacturer;

import java.util.List;
import java.util.Optional;

public interface CatalogManufacturerRepository {

    List<CatalogManufacturer> findAllWithStats();

    List<String> findActiveNames();

    Optional<CatalogManufacturer> findById(Long id);

    boolean existsByNameIgnoreCase(String name);

    CatalogManufacturer create(
            String name,
            String slug,
            String website,
            String contactEmail,
            String phone,
            boolean active
    );

    CatalogManufacturer update(
            Long id,
            String name,
            String slug,
            String website,
            String contactEmail,
            String phone,
            boolean active
    );

    void delete(Long id);
}
