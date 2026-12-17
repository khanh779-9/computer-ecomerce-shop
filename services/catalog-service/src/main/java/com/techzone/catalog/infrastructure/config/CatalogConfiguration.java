package com.techzone.catalog.infrastructure.config;

import com.techzone.catalog.application.CatalogAdminService;
import com.techzone.catalog.application.CatalogBrandService;
import com.techzone.catalog.application.CatalogImageService;
import com.techzone.catalog.application.CatalogManufacturerService;
import com.techzone.catalog.application.CatalogProductEventHandler;
import com.techzone.catalog.application.CatalogQueryService;
import com.techzone.catalog.application.CatalogReviewStatsService;
import com.techzone.catalog.application.CatalogTrendingService;
import com.techzone.catalog.domain.repository.CatalogBrandRepository;
import com.techzone.catalog.domain.repository.CatalogImageStorage;
import com.techzone.catalog.domain.repository.CatalogManufacturerRepository;
import com.techzone.catalog.domain.repository.CatalogProductImageRepository;
import com.techzone.catalog.domain.repository.CatalogProductProjectionRepository;
import com.techzone.catalog.domain.repository.CatalogProductRepository;
import com.techzone.catalog.domain.repository.CatalogTrendingRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CatalogConfiguration {

    @Bean
    CatalogQueryService catalogQueryService(CatalogProductRepository repository) {
        return new CatalogQueryService(repository);
    }

    @Bean
    CatalogReviewStatsService catalogReviewStatsService(CatalogProductRepository repository) {
        return new CatalogReviewStatsService(repository);
    }

    @Bean
    CatalogProductEventHandler catalogProductEventHandler(
            CatalogProductProjectionRepository projectionRepository
    ) {
        return new CatalogProductEventHandler(projectionRepository);
    }

    @Bean
    CatalogAdminService catalogAdminService(CatalogProductRepository repository) {
        return new CatalogAdminService(repository);
    }

    @Bean
    CatalogImageService catalogImageService(
            CatalogProductRepository productRepository,
            CatalogProductImageRepository imageRepository,
            CatalogImageStorage storage
    ) {
        return new CatalogImageService(productRepository, imageRepository, storage);
    }

    @Bean
    CatalogBrandService catalogBrandService(CatalogBrandRepository repository) {
        return new CatalogBrandService(repository);
    }

    @Bean
    CatalogManufacturerService catalogManufacturerService(
            CatalogManufacturerRepository repository
    ) {
        return new CatalogManufacturerService(repository);
    }

    @Bean
    CatalogTrendingService catalogTrendingService(CatalogTrendingRepository repository) {
        return new CatalogTrendingService(repository);
    }
}
