package com.techzone.engagement.interfaces.rest.dto;

import com.techzone.engagement.application.WishlistService.WishlistEntry;
import com.techzone.engagement.domain.model.ProductSnapshot;

import java.time.Instant;

public record WishlistItemResponse(
        Long id,
        Long productId,
        ProductSummary product,
        Instant createdAt
) {
    public static WishlistItemResponse from(WishlistEntry entry) {
        return new WishlistItemResponse(
                entry.item().id(),
                entry.item().productId(),
                entry.product() == null ? null : ProductSummary.from(entry.product()),
                entry.item().createdAt());
    }

    public record ProductSummary(
            Long id,
            String sku,
            String name,
            String brand,
            String category,
            Long price,
            Long oldPrice,
            Double rating,
            Integer reviewCount,
            Integer sold,
            Integer stock,
            String art,
            String tint,
            String imageUrl,
            String description
    ) {
        static ProductSummary from(ProductSnapshot p) {
            String imageUrl = p.imageUrl();
            if (imageUrl == null || imageUrl.isBlank()) {
                String art = p.art() != null ? p.art() : "laptop";
                imageUrl = art.startsWith("/") || art.startsWith("http")
                        ? art : "/images/products/" + art + ".svg";
            }
            return new ProductSummary(
                    p.id(), p.sku(), p.name(), p.brand(), p.category(), p.price(), p.oldPrice(),
                    p.rating(), p.reviewCount(), p.sold(), p.stock(), p.art(), p.tint(),
                    imageUrl, p.description());
        }
    }
}
