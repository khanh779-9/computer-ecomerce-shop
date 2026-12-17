package com.techzone.catalog.application;

import com.techzone.catalog.domain.exception.ProductNotFoundException;
import com.techzone.catalog.domain.model.CatalogProductImage;
import com.techzone.catalog.domain.model.UploadedCatalogImage;
import com.techzone.catalog.domain.repository.CatalogImageStorage;
import com.techzone.catalog.domain.repository.CatalogProductImageRepository;
import com.techzone.catalog.domain.repository.CatalogProductRepository;

import java.io.InputStream;
import java.util.List;

/** Product gallery use cases: upload, list, choose primary and delete. */
public final class CatalogImageService {

    private final CatalogProductRepository productRepository;
    private final CatalogProductImageRepository imageRepository;
    private final CatalogImageStorage storage;

    public CatalogImageService(
            CatalogProductRepository productRepository,
            CatalogProductImageRepository imageRepository,
            CatalogImageStorage storage
    ) {
        this.productRepository = productRepository;
        this.imageRepository = imageRepository;
        this.storage = storage;
    }

    public UploadedCatalogImage uploadOnly(
            String originalFilename,
            String contentType,
            long size,
            InputStream content
    ) {
        return storage.upload(originalFilename, contentType, size, content);
    }

    public List<CatalogProductImage> listByProduct(Long productId) {
        requireProduct(productId);
        return imageRepository.findByProductId(productId);
    }

    public CatalogProductImage uploadAndSave(
            Long productId,
            String originalFilename,
            String contentType,
            long size,
            InputStream content,
            String altText
    ) {
        requireProduct(productId);
        UploadedCatalogImage uploaded = storage.upload(
                originalFilename, contentType, size, content);
        return imageRepository.addImage(productId, uploaded, altText)
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }

    public CatalogProductImage setPrimary(Long productId, Long imageId) {
        return imageRepository.setPrimary(productId, imageId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Không tìm thấy ảnh ID: " + imageId + " của sản phẩm " + productId));
    }

    public void delete(Long productId, Long imageId) {
        if (!imageRepository.delete(productId, imageId)) {
            throw new IllegalArgumentException(
                    "Không tìm thấy ảnh ID: " + imageId + " của sản phẩm " + productId);
        }
    }

    private void requireProduct(Long productId) {
        if (productId == null || productRepository.findById(productId).isEmpty()) {
            throw new ProductNotFoundException(productId);
        }
    }
}
