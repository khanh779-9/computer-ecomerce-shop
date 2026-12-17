package com.techzone.catalog.interfaces.rest;

import com.techzone.catalog.application.CatalogManufacturerService;
import com.techzone.catalog.interfaces.rest.dto.ManufacturerRequest;
import com.techzone.catalog.interfaces.rest.dto.ManufacturerResponse;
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
@RequestMapping("/api/manufacturers")
public class ManufacturerController {

    private final CatalogManufacturerService service;

    public ManufacturerController(CatalogManufacturerService service) {
        this.service = service;
    }

    @GetMapping
    public List<ManufacturerResponse> list() {
        return service.list().stream().map(ManufacturerResponse::from).toList();
    }

    @GetMapping("/names")
    public List<String> names() {
        return service.listActiveNames();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ManufacturerResponse create(@Valid @RequestBody ManufacturerRequest request) {
        return ManufacturerResponse.from(service.create(
                request.name(),
                request.slug(),
                request.website(),
                request.contactEmail(),
                request.phone(),
                request.isActive()));
    }

    @PutMapping("/{id}")
    public ManufacturerResponse update(
            @PathVariable Long id,
            @Valid @RequestBody ManufacturerRequest request
    ) {
        return ManufacturerResponse.from(service.update(
                id,
                request.name(),
                request.slug(),
                request.website(),
                request.contactEmail(),
                request.phone(),
                request.isActive()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}
