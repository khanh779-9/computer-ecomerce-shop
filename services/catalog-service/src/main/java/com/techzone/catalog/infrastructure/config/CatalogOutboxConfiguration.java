package com.techzone.catalog.infrastructure.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(
        prefix = "techzone.messaging.catalog",
        name = "publisher-enabled",
        havingValue = "true"
)
public class CatalogOutboxConfiguration {
}
