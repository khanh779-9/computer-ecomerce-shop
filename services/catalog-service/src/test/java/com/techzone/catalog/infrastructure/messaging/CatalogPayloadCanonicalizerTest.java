package com.techzone.catalog.infrastructure.messaging;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CatalogPayloadCanonicalizerTest {

    @Test
    void canonicalPayloadMatchesMonolithContractFixture() {
        ObjectMapper objectMapper = new ObjectMapper();
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("operation", "UPSERT");
        payload.put("productId", 42L);
        payload.put("sku", "SKU-42");
        payload.put("name", "Laptop \"Pro\"");
        payload.put("brand", null);
        payload.put("category", "Laptop");
        payload.put("price", 100000L);
        payload.put("oldPrice", null);
        payload.put("rating", 5.0d);
        payload.put("reviewCount", 2);
        payload.put("sold", 3);
        payload.put("stock", 7);
        payload.put("art", "laptop");
        payload.put("tint", "#fff");
        payload.put("imageUrl", "/images/products/laptop.svg");
        payload.put("description", null);
        payload.put("createdAt", "2026-01-01T00:00:00Z");
        payload.put("updatedAt", "2026-01-02T00:00:00Z");
        payload.put("brandId", null);
        payload.put("categoryId", 8L);
        payload.put("manufacturerId", null);
        payload.put("specifications", "{}");
        payload.put("warrantyMonths", 12);
        payload.put("active", true);
        payload.put("publishedAt", null);
        payload.put("catalogVersion", 1L);

        String canonical = CatalogPayloadCanonicalizer.canonicalize(
                objectMapper.valueToTree(payload));

        String expectedCanonical = "{\"active\":true,\"art\":\"laptop\",\"brand\":null,"
                + "\"brandId\":null,\"catalogVersion\":1,\"category\":\"Laptop\","
                + "\"categoryId\":8,\"createdAt\":\"2026-01-01T00:00:00Z\","
                + "\"description\":null,\"imageUrl\":\"/images/products/laptop.svg\","
                + "\"manufacturerId\":null,\"name\":\"Laptop \\\"Pro\\\"\","
                + "\"oldPrice\":null,\"operation\":\"UPSERT\",\"price\":100000,"
                + "\"productId\":42,\"publishedAt\":null,\"rating\":5,\"reviewCount\":2,"
                + "\"sku\":\"SKU-42\",\"sold\":3,\"specifications\":\"{}\","
                + "\"stock\":7,\"tint\":\"#fff\","
                + "\"updatedAt\":\"2026-01-02T00:00:00Z\",\"warrantyMonths\":12}";

        assertEquals(expectedCanonical, canonical);
        assertEquals(
                "537b32902d616604d54db5bf95ca6116c5dfc731688d1218070587765dd2ec3a",
                CatalogPayloadCanonicalizer.sha256(canonical));
    }
}
