package com.techzone.catalog.application;

import com.techzone.catalog.domain.exception.CatalogConflictException;
import com.techzone.catalog.domain.model.CatalogManufacturer;
import com.techzone.catalog.domain.repository.CatalogManufacturerRepository;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class CatalogManufacturerService {

    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");

    private final CatalogManufacturerRepository repository;

    public CatalogManufacturerService(CatalogManufacturerRepository repository) {
        this.repository = repository;
    }

    public List<CatalogManufacturer> list() {
        return repository.findAllWithStats();
    }

    public List<String> listActiveNames() {
        return repository.findActiveNames();
    }

    public CatalogManufacturer create(
            String rawName,
            String explicitSlug,
            String website,
            String contactEmail,
            String phone,
            Boolean isActive
    ) {
        String name = requireName(rawName);
        if (repository.existsByNameIgnoreCase(name)) {
            throw new CatalogConflictException(
                    "Nhà sản xuất '" + name + "' đã tồn tại trong hệ thống");
        }
        return repository.create(
                name,
                slugOf(name, explicitSlug),
                website,
                contactEmail,
                phone,
                isActive == null || isActive
        );
    }

    public CatalogManufacturer update(
            Long id,
            String rawName,
            String explicitSlug,
            String website,
            String contactEmail,
            String phone,
            Boolean isActive
    ) {
        CatalogManufacturer manufacturer = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Không tìm thấy nhà sản xuất ID: " + id));
        String name = requireName(rawName);
        if (!manufacturer.name().equalsIgnoreCase(name)
                && repository.existsByNameIgnoreCase(name)) {
            throw new CatalogConflictException(
                    "Nhà sản xuất '" + name + "' đã tồn tại trong hệ thống");
        }
        String slug;
        if (explicitSlug != null && !explicitSlug.isBlank()) {
            slug = explicitSlug.trim().toLowerCase(Locale.ROOT);
        } else if (!manufacturer.name().equals(name)) {
            slug = slugOf(name, null);
        } else {
            slug = manufacturer.slug();
        }
        boolean active = isActive != null
                ? isActive
                : Boolean.TRUE.equals(manufacturer.isActive());
        return repository.update(id, name, slug, website, contactEmail, phone, active);
    }

    public void delete(Long id) {
        if (repository.findById(id).isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy nhà sản xuất ID: " + id);
        }
        repository.delete(id);
    }

    private String requireName(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Nhập tên nhà sản xuất");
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
        return slug.isBlank() ? "mfr-" + System.currentTimeMillis() : slug;
    }
}
