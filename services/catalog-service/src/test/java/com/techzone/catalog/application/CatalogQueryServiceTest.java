package com.techzone.catalog.application;

import com.techzone.catalog.domain.exception.ProductNotFoundException;
import com.techzone.catalog.domain.model.CatalogProduct;
import com.techzone.catalog.domain.repository.CatalogProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogQueryServiceTest {

    @Mock
    private CatalogProductRepository repository;

    private CatalogQueryService service;

    @BeforeEach
    void setUp() {
        service = new CatalogQueryService(repository);
    }

    @Test
    void normalizesSearchAndCategoryBeforeCallingThePort() {
        when(repository.findActive("laptop", "Laptop")).thenReturn(List.of(product()));

        var result = service.findProducts("  laptop  ", "  Laptop  ");

        assertEquals(1, result.size());
        verify(repository).findActive("laptop", "Laptop");
    }

    @Test
    void treatsAllCategoriesAsNoCategoryFilter() {
        when(repository.findActive(null, null)).thenReturn(List.of());

        service.findProducts(null, "Tất cả");

        verify(repository).findActive(null, null);
    }

    @Test
    void missingProductIsAUseCaseError() {
        when(repository.findActiveById(99L)).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class, () -> service.getProduct(99L));
    }

    @Test
    void returnsOnlyTheRequestedProduct() {
        when(repository.findActiveById(7L)).thenReturn(Optional.of(product()));

        assertEquals(7L, service.getProduct(7L).id());
    }

    private CatalogProduct product() {
        return new CatalogProduct(
                7L,
                "SKU-7",
                "Laptop",
                "Brand",
                "Laptop",
                1000L,
                1200L,
                4.5,
                2,
                3,
                4,
                "laptop",
                "#fff",
                null,
                "Description",
                Instant.parse("2026-01-01T00:00:00Z"),
                1L,
                2L,
                3L,
                "{}",
                12,
                true,
                Instant.parse("2026-01-01T00:00:00Z")
        );
    }
}
