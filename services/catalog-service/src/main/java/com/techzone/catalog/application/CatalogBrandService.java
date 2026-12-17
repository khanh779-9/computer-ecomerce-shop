package com.techzone.catalog.application;

import com.techzone.catalog.domain.exception.CatalogConflictException;
import com.techzone.catalog.domain.model.CatalogBrand;
import com.techzone.catalog.domain.repository.CatalogBrandRepository;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class CatalogBrandService {

    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");

    private final CatalogBrandRepository repository;

    public CatalogBrandService(CatalogBrandRepository repository) {
        this.repository = repository;
    }

    public List<CatalogBrand> list() {
        return repository.findAllWithStats();
    }

    public List<String> listNames() {
        return repository.findAllNames();
    }

    public CatalogBrand create(String rawName, String explicitSlug, Boolean isActive) {
        String name = requireName(rawName);
        if (repository.existsByNameIgnoreCase(name)) {
            throw new CatalogConflictException("Hãng '" + name + "' đã tồn tại trong hệ thống");
        }
        return repository.create(name, slugOf(name, explicitSlug), isActive == null || isActive);
    }

    public CatalogBrand update(Long id, String rawName, String explicitSlug, Boolean isActive) {
        CatalogBrand brand = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hãng ID: " + id));
        String name = requireName(rawName);
        if (!brand.name().equalsIgnoreCase(name) && repository.existsByNameIgnoreCase(name)) {
            throw new CatalogConflictException("Hãng '" + name + "' đã tồn tại trong hệ thống");
        }
        String slug;
        if (explicitSlug != null && !explicitSlug.isBlank()) {
            slug = explicitSlug.trim().toLowerCase(Locale.ROOT);
        } else if (!brand.name().equals(name)) {
            slug = slugOf(name, null);
        } else {
            slug = brand.slug();
        }
        boolean active = isActive != null
                ? isActive
                : Boolean.TRUE.equals(brand.isActive());
        return repository.update(id, name, slug, active);
    }

    public void delete(Long id) {
        if (repository.findById(id).isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy hãng ID: " + id);
        }
        repository.delete(id);
    }

    private String requireName(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Nhập tên hãng");
        }
        return value.trim();
    }

    private String slugOf(String name, String explicitSlug) {
        if (explicitSlug != null && !explicitSlug.isBlank()) {
            return explicitSlug.trim().toLowerCase(Locale.ROOT);
        }
        String normalized = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        String slug = NON_ALPHANUMERIC.matcher(normalized.toLowerCase(Locale.ROOT))
                .replaceAll("-")
                .replaceAll("^-+|-+$", "");
        return slug.isBlank() ? "brand-" + System.currentTimeMillis() : slug;
    }
}
