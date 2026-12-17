package com.techzone.catalog.interfaces.rest;

import com.techzone.catalog.application.CatalogBrandService;
import com.techzone.catalog.interfaces.rest.dto.BrandRequest;
import com.techzone.catalog.interfaces.rest.dto.BrandResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/brands")
public class BrandController {

    private final CatalogBrandService service;

    public BrandController(CatalogBrandService service) {
        this.service = service;
    }

    @GetMapping
    public List<BrandResponse> list() {
        return service.list().stream().map(BrandResponse::from).toList();
    }

    @GetMapping("/names")
    public List<String> names() {
        return service.listNames();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BrandResponse create(@Valid @RequestBody BrandRequest request) {
        return BrandResponse.from(service.create(
                request.name(), request.slug(), request.isActive()));
    }

    @PutMapping("/{id}")
    public BrandResponse update(
            @PathVariable Long id,
            @Valid @RequestBody BrandRequest request
    ) {
        return BrandResponse.from(service.update(
                id, request.name(), request.slug(), request.isActive()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}
