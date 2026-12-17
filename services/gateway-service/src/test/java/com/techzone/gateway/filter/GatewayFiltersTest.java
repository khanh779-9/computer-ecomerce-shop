package com.techzone.gateway.filter;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GatewayFiltersTest {

    @Test
    void blocksInternalServicePaths() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/catalog/v1/internal/products").build());
        AtomicBoolean called = new AtomicBoolean(false);
        WebFilterChain chain = ex -> {
            called.set(true);
            return Mono.empty();
        };

        new InternalPathBlockWebFilter().filter(exchange, chain).block();

        assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode());
        assertFalse(called.get());
        String body = exchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("NOT_FOUND"));
    }

    @Test
    void rejectsUnknownLegacyApiPath() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/unknown/resource").build());
        AtomicBoolean called = new AtomicBoolean(false);

        new UnknownApiNotFoundWebFilter().filter(exchange, ex -> {
            called.set(true);
            return Mono.empty();
        }).block();

        assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode());
        assertFalse(called.get());
    }

    @Test
    void allowsKnownApiPathThroughFilters() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products").build());
        AtomicBoolean called = new AtomicBoolean(false);

        new UnknownApiNotFoundWebFilter().filter(exchange, ex -> {
            called.set(true);
            return Mono.empty();
        }).block();

        assertTrue(called.get());
    }

    @Test
    void propagatesSafeCorrelationIdAndReplacesUnsafeOne() {
        MockServerWebExchange unsafe = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products")
                        .header("X-Correlation-ID", "bad id with spaces")
                        .build());
        AtomicReference<String> forwarded = new AtomicReference<>();
        new CorrelationIdWebFilter().filter(unsafe, ex -> {
            forwarded.set(ex.getRequest().getHeaders().getFirst("X-Correlation-ID"));
            return Mono.empty();
        }).block();
        assertNotNull(forwarded.get());
        assertTrue(forwarded.get().matches("[A-Za-z0-9._:-]{8,128}"));
        assertEquals(forwarded.get(), unsafe.getResponse().getHeaders().getFirst("X-Correlation-ID"));

        MockServerWebExchange safe = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products")
                        .header("X-Correlation-ID", "req-12345678")
                        .build());
        new CorrelationIdWebFilter().filter(safe, ex -> Mono.empty()).block();
        assertEquals("req-12345678", safe.getResponse().getHeaders().getFirst("X-Correlation-ID"));
    }

    @Test
    void rateLimitsApiRequestsPerClient() {
        RateLimitWebFilter filter = new RateLimitWebFilter();
        int lastStatus = 200;
        for (int i = 0; i < RateLimitWebFilter.API_LIMIT_PER_SECOND + 1; i++) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/products")
                            .remoteAddress(new InetSocketAddress("127.0.0.1", 5000 + i))
                            .build());
            filter.filter(exchange, ex -> Mono.empty()).block();
            Integer status = exchange.getResponse().getStatusCode() == null
                    ? 200
                    : exchange.getResponse().getStatusCode().value();
            lastStatus = status;
        }
        assertEquals(429, lastStatus);
    }
}
