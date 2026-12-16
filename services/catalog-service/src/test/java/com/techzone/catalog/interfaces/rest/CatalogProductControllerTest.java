package com.techzone.catalog.interfaces.rest;

import com.techzone.catalog.application.CatalogQueryService;
import com.techzone.catalog.domain.exception.ProductNotFoundException;
import com.techzone.catalog.domain.model.CatalogProduct;
import com.techzone.catalog.interfaces.web.CorrelationIdFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CatalogProductControllerTest {

    private CatalogQueryService queryService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        queryService = mock(CatalogQueryService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new CatalogProductController(queryService))
                .setControllerAdvice(new ApiExceptionHandler())
                .addFilters(new CorrelationIdFilter())
                .build();
    }

    @Test
    void listReturnsTheVersionedProductContractAndCorrelationId() throws Exception {
        when(queryService.findProducts("laptop", null)).thenReturn(List.of(product()));

        mockMvc.perform(get("/api/catalog/v1/products")
                        .param("search", "laptop")
                        .header("X-Correlation-ID", "catalog-contract-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-ID", "catalog-contract-123"))
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].sku").value("SKU-7"))
                .andExpect(jsonPath("$[0].name").value("Laptop"))
                .andExpect(jsonPath("$[0].price").value(1000))
                .andExpect(jsonPath("$[0].specifications").value("{}"))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[0].imageUrl").value("/images/products/laptop.svg"));

        verify(queryService).findProducts("laptop", null);
    }

    @Test
    void unsafeCorrelationIdIsReplaced() throws Exception {
        when(queryService.findCategories()).thenReturn(List.of("Laptop"));

        mockMvc.perform(get("/api/catalog/v1/products/categories")
                        .header("X-Correlation-ID", "unsafe correlation id"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-ID", not(emptyOrNullString())))
                .andExpect(jsonPath("$[0]").value("Laptop"));
    }

    @Test
    void missingProductUsesStableNotFoundContract() throws Exception {
        when(queryService.getProduct(99L)).thenThrow(new ProductNotFoundException(99L));

        mockMvc.perform(get("/api/catalog/v1/products/99")
                        .header("X-Correlation-ID", "catalog-missing-123"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"))
                .andExpect(jsonPath("$.correlationId").value("catalog-missing-123"));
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
