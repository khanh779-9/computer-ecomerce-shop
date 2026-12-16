package com.techzone.catalog.infrastructure.config;

import com.techzone.catalog.application.CatalogProductEventHandler;
import com.techzone.catalog.application.CatalogQueryService;
import com.techzone.catalog.domain.repository.CatalogProductProjectionRepository;
import com.techzone.catalog.domain.repository.CatalogProductRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CatalogConfiguration {

    @Bean
    CatalogQueryService catalogQueryService(CatalogProductRepository repository) {
        return new CatalogQueryService(repository);
    }

    @Bean
    CatalogProductEventHandler catalogProductEventHandler(
            CatalogProductProjectionRepository projectionRepository
    ) {
        return new CatalogProductEventHandler(projectionRepository);
    }
}
