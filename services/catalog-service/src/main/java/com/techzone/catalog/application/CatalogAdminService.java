package com.techzone.catalog.application;

import com.techzone.catalog.domain.exception.CatalogConflictException;
import com.techzone.catalog.domain.exception.ProductNotFoundException;
import com.techzone.catalog.domain.model.CatalogProduct;
import com.techzone.catalog.domain.model.CatalogProductDraft;
import com.techzone.catalog.domain.repository.CatalogProductRepository;

/**
 * Product administration use cases ported from the monolith with the same
 * defaults, validation and deactivate-as-delete behavior.
 */
public final class CatalogAdminService {

    private final CatalogProductRepository repository;

    public CatalogAdminService(CatalogProductRepository repository) {
        this.repository = repository;
    }

    public CatalogProduct create(CatalogProductDraft req) {
        if (req == null) {
            throw new IllegalArgumentException("Dữ liệu sản phẩm không được để trống");
        }
        String name = requiredText(req.name(), "Tên sản phẩm");
        String category = requiredText(req.category(), "Danh mục");
        Long price = requirePrice(req.price());
        String art = req.art() != null ? req.art() : "laptop";
        String imageUrl = req.imageUrl();
        if (imageUrl == null || imageUrl.isBlank()) {
            imageUrl = defaultImageUrl(art);
        }

        CatalogProductDraft normalized = new CatalogProductDraft(
                hasText(req.sku()) ? req.sku() : "SKU-" + System.currentTimeMillis(),
                name,
                req.brand() != null ? req.brand() : "Khác",
                category,
                price,
                req.oldPrice() != null ? req.oldPrice() : price,
                req.rating() != null ? req.rating() : 5.0d,
                nonNegative(req.reviewCount(), 0, "reviewCount"),
                nonNegative(req.sold(), 0, "sold"),
                req.stock() != null ? nonNegative(req.stock(), 0, "stock") : 10,
                art,
                req.tint() != null ? req.tint() : "#c7d2fe",
                imageUrl,
                req.description(),
                req.brandId(),
                req.categoryId(),
                req.manufacturerId(),
                hasText(req.specifications()) ? req.specifications() : "{}",
                req.warrantyMonths() != null
                        ? nonNegative(req.warrantyMonths(), 12, "warrantyMonths")
                        : 12,
                req.active() != null ? req.active() : true,
                req.publishedAt()
        );
        return repository.create(normalized);
    }

    public CatalogProduct update(Long id, CatalogProductDraft req) {
        if (id == null) {
            throw new IllegalArgumentException("Thiếu productId");
        }
        if (req == null) {
            throw new IllegalArgumentException("Dữ liệu sản phẩm không được để trống");
        }
        CatalogProduct existing = repository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));

        String name = requiredText(req.name(), "Tên sản phẩm");
        String category = requiredText(req.category(), "Danh mục");
        Long price = requirePrice(req.price());

        CatalogProductDraft merged = new CatalogProductDraft(
                hasText(req.sku()) ? req.sku() : existing.sku(),
                name,
                req.brand() != null ? req.brand() : defaultText(existing.brand(), "Khác"),
                category,
                price,
                req.oldPrice() != null ? req.oldPrice() : existing.oldPrice(),
                req.rating() != null
                        ? req.rating()
                        : (existing.rating() != null ? existing.rating() : 5.0d),
                req.reviewCount() != null
                        ? nonNegative(req.reviewCount(), 0, "reviewCount")
                        : nonNegative(existing.reviewCount(), 0, "reviewCount"),
                req.sold() != null
                        ? nonNegative(req.sold(), 0, "sold")
                        : nonNegative(existing.sold(), 0, "sold"),
                req.stock() != null
                        ? nonNegative(req.stock(), 0, "stock")
                        : nonNegative(existing.stock(), 0, "stock"),
                req.art() != null ? req.art() : defaultText(existing.art(), "laptop"),
                req.tint() != null ? req.tint() : defaultText(existing.tint(), "#c7d2fe"),
                req.imageUrl() != null ? req.imageUrl() : existing.imageUrl(),
                req.description() != null ? req.description() : existing.description(),
                req.brandId() != null ? req.brandId() : existing.brandId(),
                req.categoryId() != null ? req.categoryId() : existing.categoryId(),
                req.manufacturerId() != null ? req.manufacturerId() : existing.manufacturerId(),
                req.specifications() != null
                        ? req.specifications()
                        : defaultText(existing.specifications(), "{}"),
                req.warrantyMonths() != null
                        ? nonNegative(req.warrantyMonths(), 12, "warrantyMonths")
                        : nonNegative(existing.warrantyMonths(), 12, "warrantyMonths"),
                req.active() != null ? req.active() : existing.active(),
                req.publishedAt() != null ? req.publishedAt() : existing.publishedAt()
        );
        return repository.update(id, merged)
                .orElseThrow(() -> new ProductNotFoundException(id));
    }

    public void delete(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("Thiếu productId");
        }
        repository.deactivate(id).orElseThrow(() -> new ProductNotFoundException(id));
    }

    private String defaultImageUrl(String art) {
        return art.startsWith("/") || art.startsWith("http")
                ? art
                : "/images/products/" + art + ".svg";
    }

    private String requiredText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " không được để trống");
        }
        return value;
    }

    private Long requirePrice(Long price) {
        if (price == null) {
            throw new IllegalArgumentException("Giá sản phẩm không được để trống");
        }
        if (price <= 0) {
            throw new IllegalArgumentException("Giá sản phẩm phải lớn hơn 0");
        }
        return price;
    }

    private int nonNegative(Integer value, int fallback, String field) {
        if (value == null) {
            return fallback;
        }
        if (value < 0) {
            throw new IllegalArgumentException(field + " không được âm");
        }
        return value;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String defaultText(String value, String fallback) {
        return hasText(value) ? value : fallback;
    }
}
