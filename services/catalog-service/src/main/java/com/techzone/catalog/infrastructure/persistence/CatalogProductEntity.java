package com.techzone.catalog.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** JPA persistence model. It never leaves the infrastructure layer. */
@Entity
@Table(name = "products", schema = "catalog")
@Getter
@Setter
@NoArgsConstructor
public class CatalogProductEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String sku;

    @Column(nullable = false, length = 300)
    private String name;

    @Column(length = 100)
    private String brand;

    @Column(length = 100)
    private String category;

    @Column(name = "brand_id")
    private Long brandId;

    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "manufacturer_id")
    private Long manufacturerId;

    @Column(nullable = false)
    private Long price;

    @Column(name = "old_price")
    private Long oldPrice;

    @Column
    private Double rating;

    @Column(name = "review_count", nullable = false)
    private Integer reviewCount;

    @Column(nullable = false)
    private Integer sold;

    @Column(nullable = false)
    private Integer stock;

    @Column(length = 50)
    private String art;

    @Column(length = 30)
    private String tint;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "specifications", nullable = false, columnDefinition = "jsonb")
    private String specifications;

    @Column(name = "warranty_months", nullable = false)
    private Integer warrantyMonths;

    @Column(name = "is_active", nullable = false)
    private Boolean active;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "source_updated_at")
    private Instant sourceUpdatedAt;

    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt;

    @Column(name = "catalog_version", nullable = false)
    private Long catalogVersion;

    @Column(name = "source_version", nullable = false)
    private Long sourceVersion;

    @Column(name = "last_event_id", length = 160)
    private String lastEventId;

    @Column(name = "last_event_type", length = 100)
    private String lastEventType;

    @Column(name = "last_payload_hash", length = 64)
    private String lastPayloadHash;
}
