package com.techzone.catalog.domain.model;

/** Result of storing an image object in object storage. */
public record UploadedCatalogImage(String url, String objectName) {
}
