package com.techzone.catalog.domain.repository;

import com.techzone.catalog.domain.model.CatalogBrand;

import java.util.List;
import java.util.Optional;

public interface CatalogBrandRepository {

    List<CatalogBrand> findAllWithStats();

    List<String> findAllNames();

    Optional<CatalogBrand> findById(Long id);

    boolean existsByNameIgnoreCase(String name);

    CatalogBrand create(String name, String slug, boolean active);

    CatalogBrand update(Long id, String name, String slug, boolean active);

    void delete(Long id);
}
