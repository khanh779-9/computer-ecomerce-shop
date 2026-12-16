package com.techzone.catalog.interfaces.rest;

import com.techzone.catalog.application.CatalogQueryService;
import com.techzone.catalog.interfaces.rest.dto.CatalogProductResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/catalog/v1/products")
public class CatalogProductController {

    private final CatalogQueryService queryService;

    public CatalogProductController(CatalogQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping
    public List<CatalogProductResponse> find(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String category
    ) {
        return queryService.findProducts(search, category).stream()
                .map(CatalogProductResponse::from)
                .toList();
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
}
