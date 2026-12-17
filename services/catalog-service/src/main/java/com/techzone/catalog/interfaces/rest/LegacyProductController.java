package com.techzone.catalog.interfaces.rest;

import com.techzone.catalog.application.CatalogAdminService;
import com.techzone.catalog.application.CatalogImageService;
import com.techzone.catalog.application.CatalogQueryService;
import com.techzone.catalog.application.CatalogTrendingService;
import com.techzone.catalog.domain.model.CatalogProductImage;
import com.techzone.catalog.domain.model.UploadedCatalogImage;
import com.techzone.catalog.interfaces.rest.dto.CatalogProductResponse;
import com.techzone.catalog.interfaces.rest.dto.ProductImageResponse;
import com.techzone.catalog.interfaces.rest.dto.ProductImageUploadResponse;
import com.techzone.catalog.interfaces.rest.dto.ProductUpsertRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/** Legacy /api/products contract routed from the gateway to Catalog. */
@RestController
@RequestMapping("/api/products")
public class LegacyProductController {

    private final CatalogQueryService queryService;
    private final CatalogAdminService adminService;
    private final CatalogImageService imageService;
    private final CatalogTrendingService trendingService;

    public LegacyProductController(
            CatalogQueryService queryService,
            CatalogAdminService adminService,
            CatalogImageService imageService,
            CatalogTrendingService trendingService
    ) {
        this.queryService = queryService;
        this.adminService = adminService;
        this.imageService = imageService;
        this.trendingService = trendingService;
    }

    @GetMapping
    public List<CatalogProductResponse> find(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String category
    ) {
        List<CatalogProductResponse> result = queryService.findProducts(search, category).stream()
                .map(CatalogProductResponse::from)
                .toList();
        if (search != null && !search.isBlank()) {
            trendingService.recordSearch(search);
        }
        return result;
    }

    @GetMapping("/trending-searches")
    public List<String> trendingSearches() {
        return trendingService.getTrendingSearches();
    }

    @GetMapping("/categories")
    public List<String> categories() {
        return queryService.findCategories();
    }

    @GetMapping("/bestsellers")
    public List<CatalogProductResponse> bestSellers() {
        return queryService.findBestSellers().stream()
                .map(CatalogProductResponse::from)
                .toList();
    }

    @GetMapping("/latest")
    public List<CatalogProductResponse> latest() {
        return queryService.findLatest().stream()
                .map(CatalogProductResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public CatalogProductResponse get(@PathVariable Long id) {
        return CatalogProductResponse.from(queryService.getProduct(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogProductResponse create(@Valid @RequestBody ProductUpsertRequest request) {
        return CatalogProductResponse.from(adminService.create(request.toDraft()));
    }

    @PutMapping("/{id}")
    public CatalogProductResponse update(
            @PathVariable Long id,
            @Valid @RequestBody ProductUpsertRequest request
    ) {
        return CatalogProductResponse.from(adminService.update(id, request.toDraft()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        adminService.delete(id);
    }

    @PostMapping("/images")
    public ProductImageUploadResponse uploadImage(
            @RequestParam("file") MultipartFile file
    ) throws IOException {
        UploadedCatalogImage uploaded = imageService.uploadOnly(
                file.getOriginalFilename(),
                file.getContentType(),
                file.getSize(),
                file.getInputStream());
        return new ProductImageUploadResponse(uploaded.url(), uploaded.objectName());
    }

    @GetMapping("/{id}/images")
    public List<ProductImageResponse> listImages(@PathVariable Long id) {
        return imageService.listByProduct(id).stream()
                .map(ProductImageResponse::from)
                .toList();
    }

    @PostMapping("/{id}/images")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductImageResponse uploadProductImage(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "altText", required = false) String altText
    ) throws IOException {
        CatalogProductImage image = imageService.uploadAndSave(
                id,
                file.getOriginalFilename(),
                file.getContentType(),
                file.getSize(),
                file.getInputStream(),
                altText);
        return ProductImageResponse.from(image);
    }

    @PatchMapping("/{id}/images/{imageId}/primary")
    public ProductImageResponse setPrimary(
            @PathVariable Long id,
            @PathVariable Long imageId
    ) {
        return ProductImageResponse.from(imageService.setPrimary(id, imageId));
    }

    @DeleteMapping("/{id}/images/{imageId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteImage(@PathVariable Long id, @PathVariable Long imageId) {
        imageService.delete(id, imageId);
    }
}
