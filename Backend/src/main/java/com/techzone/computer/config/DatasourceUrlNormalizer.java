package com.techzone.computer.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.HashMap;
import java.util.Map;

/**
 * Normalizes deployment-friendly database URLs before datasource binding.
 *
 * Explicit Spring datasource properties remain authoritative when no
 * DB_URL/DATABASE_URL value is supplied.
 */
public class DatasourceUrlNormalizer implements EnvironmentPostProcessor, Ordered {

    private static final String DATASOURCE_URL = "spring.datasource.url";
    private static final String DATASOURCE_USERNAME = "spring.datasource.username";
    private static final String DATASOURCE_PASSWORD = "spring.datasource.password";

    @Override
    public void postProcessEnvironment(
            ConfigurableEnvironment environment,
            SpringApplication application
    ) {
        String url = firstNonBlank(
                environment.getProperty("DB_URL"),
                environment.getProperty("DATABASE_URL")
        );
        if (url == null || url.isBlank()) {
            // Do not inject localhost defaults at highest precedence. This
            // would unexpectedly override SPRING_DATASOURCE_* or a managed
            // platform's standard datasource configuration.
            return;
        }

        Map<String, Object> overrides = new HashMap<>();
        overrides.put(DATASOURCE_URL, normalizeJdbcUrl(url.trim()));

        String username = firstNonBlank(
                environment.getProperty("DB_USERNAME"),
                environment.getProperty("DATABASE_USERNAME")
        );
        if (username == null || username.isBlank()) {
            username = extractUserFromUrl(url);
        }
        if (username != null && !username.isBlank()) {
            overrides.put(DATASOURCE_USERNAME, username.trim());
        }

        String password = firstNonBlank(
                environment.getProperty("DB_PASSWORD"),
                environment.getProperty("DATABASE_PASSWORD")
        );
        if (password == null || password.isBlank()) {
            password = extractPasswordFromUrl(url);
        }
        if (password != null && !password.isBlank()) {
            overrides.put(DATASOURCE_PASSWORD, password);
        }

        environment.getPropertySources().addFirst(
                new MapPropertySource("techzoneDatasourceNormalizer", overrides)
        );
    }

    static String normalizeJdbcUrl(String url) {
        String scheme = "jdbc:postgresql:";
        String body = url;
        if (url.startsWith("jdbc:")) {
            int afterScheme = url.indexOf("://");
            if (afterScheme > 0) {
                scheme = url.substring(0, afterScheme + 1);
                body = url.substring(afterScheme + 3);
            } else {
                return url;
            }
        } else {
            int schemeEnd = url.indexOf("://");
            if (schemeEnd < 0) {
                return "jdbc:postgresql://" + url;
            }
            body = url.substring(schemeEnd + 3);
        }

        String query = "";
        int queryIndex = body.indexOf('?');
        if (queryIndex >= 0) {
            query = body.substring(queryIndex + 1);
            body = body.substring(0, queryIndex);
        }

        // Strip user:password@ from the JDBC authority. Credentials are
        // carried only in the dedicated datasource properties.
        int at = body.lastIndexOf('@');
        if (at >= 0) {
            body = body.substring(at + 1);
        }

        String normalized = scheme + "//" + body;
        if (normalized.contains("aivencloud.com") && !query.contains("sslmode=")) {
            query = query.isBlank() ? "sslmode=require" : query + "&sslmode=require";
        }
        if (!query.isBlank()) {
            normalized = normalized + "?" + query;
        }
        return normalized;
    }

    private static String extractUserFromUrl(String url) {
        String authority = authority(url);
        if (authority == null) {
            return null;
        }
        int at = authority.indexOf('@');
        if (at <= 0) {
            return null;
        }
        String credentials = authority.substring(0, at);
        int colon = credentials.indexOf(':');
        return colon > 0 ? credentials.substring(0, colon) : credentials;
    }

    private static String extractPasswordFromUrl(String url) {
        String authority = authority(url);
        if (authority == null) {
            return null;
        }
        int at = authority.indexOf('@');
        if (at <= 0) {
            return null;
        }
        String credentials = authority.substring(0, at);
        int colon = credentials.indexOf(':');
        return colon >= 0 ? credentials.substring(colon + 1) : null;
    }

    private static String authority(String url) {
        int schemeEnd = url.indexOf("://");
        if (schemeEnd < 0) {
            return null;
        }
        return url.substring(schemeEnd + 3);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 11;
    }
}
