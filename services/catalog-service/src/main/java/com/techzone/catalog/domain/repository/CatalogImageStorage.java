package com.techzone.catalog.domain.repository;

import com.techzone.catalog.domain.model.UploadedCatalogImage;

import java.io.InputStream;

/** Object-storage port used for product gallery uploads. */
public interface CatalogImageStorage {

    UploadedCatalogImage upload(
            String originalFilename,
            String contentType,
            long size,
            InputStream content
    );
}
