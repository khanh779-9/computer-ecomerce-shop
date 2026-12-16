package com.techzone.computer.modules.product.event;

import com.techzone.computer.modules.outbox.service.OutboxService;
import com.techzone.computer.modules.product.entity.Product;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes a full Catalog product snapshot to the transactional outbox. The
 * consumer never reads the monolith database, so the event is self-contained.
 */
@Service
@RequiredArgsConstructor
public class CatalogProductEventPublisher {

    public static final String EVENT_TYPE = "catalog.product.changed";
    public static final String ROUTING_KEY = "catalog.product.changed";
    public static final int EVENT_VERSION = 1;

    private final OutboxService outboxService;

    public void publish(Product product, String operation) {
        if (product == null || product.getId() == null) {
            throw new IllegalArgumentException("Product event yêu cầu product đã được lưu");
        }
        if (product.getCatalogVersion() == null || product.getCatalogVersion() <= 0) {
            throw new IllegalStateException(
                    "Product event yêu cầu catalogVersion > 0 cho product " + product.getId());
        }

        outboxService.enqueueExternal(
                "catalog-product-" + product.getId() + "-v" + product.getCatalogVersion(),
                "Product",
                product.getId().toString(),
                EVENT_TYPE,
                EVENT_VERSION,
                ROUTING_KEY,
                payload(product, operation)
        );
    }

    private Map<String, Object> payload(Product product, String operation) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("operation", operation == null || operation.isBlank() ? "UPSERT" : operation);
        payload.put("productId", product.getId());
        payload.put("sku", product.getSku());
        payload.put("name", product.getName());
        payload.put("brand", product.getBrand());
        payload.put("category", product.getCategory());
        payload.put("price", product.getPrice());
        payload.put("oldPrice", product.getOldPrice());
        payload.put("rating", product.getRating());
        payload.put("reviewCount", product.getReviewCount());
        payload.put("sold", product.getSold());
        payload.put("stock", product.getStock());
        payload.put("art", product.getArt());
        payload.put("tint", product.getTint());
        payload.put("imageUrl", imageUrl(product));
        payload.put("description", product.getDescription());
        payload.put("createdAt", instant(product.getCreatedAt()));
        payload.put("updatedAt", instant(product.getUpdatedAt()));
        payload.put("brandId", product.getBrandId());
        payload.put("categoryId", product.getCategoryId());
        payload.put("manufacturerId", product.getManufacturerId());
        payload.put("specifications", product.getSpecifications());
        payload.put("warrantyMonths", product.getWarrantyMonths());
        payload.put("active", Boolean.TRUE.equals(product.getActive()));
        payload.put("publishedAt", instant(product.getPublishedAt()));
        payload.put("catalogVersion", product.getCatalogVersion());
        return payload;
    }

    private String imageUrl(Product product) {
        String candidate = product.getImageUrl();
        if (candidate == null || candidate.isBlank()) {
            String art = product.getArt() != null ? product.getArt() : "laptop";
            candidate = art.startsWith("/") || art.startsWith("http")
                    ? art
                    : "/images/products/" + art + ".svg";
        }
        return candidate;
    }

    private String instant(Instant value) {
        return value == null ? null : value.toString();
    }
}
