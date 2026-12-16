package com.techzone.computer.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class DatasourceUrlNormalizerTest {

    @Test
    void normalizesUrlAndUsesConfiguredCredentials() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("DB_URL", "postgresql://db-user:db-pass@db.internal:5432/shop")
                .withProperty("DB_USERNAME", "configured-user")
                .withProperty("DB_PASSWORD", "configured-pass");
        DatasourceUrlNormalizer normalizer = new DatasourceUrlNormalizer();

        normalizer.postProcessEnvironment(environment, mock(SpringApplication.class));

        assertEquals(
                "jdbc:postgresql://db.internal:5432/shop",
                environment.getProperty("spring.datasource.url")
        );
        assertEquals("configured-user", environment.getProperty("spring.datasource.username"));
        assertEquals("configured-pass", environment.getProperty("spring.datasource.password"));
    }

    @Test
    void extractsCredentialsWhenTheyAreOnlyPresentInUrl() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("DB_URL", "postgresql://db-user:db-pass@db.internal:5432/shop");
        DatasourceUrlNormalizer normalizer = new DatasourceUrlNormalizer();

        normalizer.postProcessEnvironment(environment, mock(SpringApplication.class));

        assertEquals("db-user", environment.getProperty("spring.datasource.username"));
        assertEquals("db-pass", environment.getProperty("spring.datasource.password"));
    }

    @Test
    void doesNotOverrideStandardSpringDatasourcePropertiesWithoutDbUrl() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty(
                        "spring.datasource.url",
                        "jdbc:postgresql://managed.internal:5432/managed"
                );
        DatasourceUrlNormalizer normalizer = new DatasourceUrlNormalizer();

        normalizer.postProcessEnvironment(environment, mock(SpringApplication.class));

        assertEquals(
                "jdbc:postgresql://managed.internal:5432/managed",
                environment.getProperty("spring.datasource.url")
        );
    }
}
