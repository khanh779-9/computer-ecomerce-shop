package com.techzone.gateway.filter;

import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lightweight in-memory edge rate limit equivalent to the previous nginx
 * zones: 10 req/s per IP for login/register, 40 req/s per IP for other APIs.
 * For multi-replica production deployments this should move to a Redis-backed
 * RequestRateLimiter or ingress-level limiter.
 */
@Component
@Order(-500)
public class RateLimitWebFilter implements WebFilter {

    static final int AUTH_LIMIT_PER_SECOND = 10;
    static final int API_LIMIT_PER_SECOND = 40;
    private static final int MAX_TRACKED_KEYS = 50_000;

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().pathWithinApplication().value();
        if (!path.startsWith("/api/")) {
            return chain.filter(exchange);
        }
        boolean auth = path.equals("/api/auth/login")
                || path.equals("/api/auth/register")
                || path.startsWith("/api/identity/v1/auth/");
        int limit = auth ? AUTH_LIMIT_PER_SECOND : API_LIMIT_PER_SECOND;
        String ip = resolveClientIp(exchange);
        String key = ip + (auth ? "|auth" : "|api");
        long nowSecond = Instant.now().getEpochSecond();
        Window window = windows.compute(key, (ignored, current) ->
                current == null || current.epochSecond() != nowSecond
                        ? new Window(nowSecond, new AtomicInteger(0))
                        : current);
        if (window.counter().incrementAndGet() > limit) {
            return GatewayErrorResponses.write(
                    exchange, HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                    "Too many requests");
        }
        if (windows.size() > MAX_TRACKED_KEYS) {
            windows.clear();
        }
        return chain.filter(exchange);
    }

    private String resolveClientIp(ServerWebExchange exchange) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        if (remote == null || remote.getAddress() == null) {
            return "unknown";
        }
        return remote.getAddress().getHostAddress();
    }

    private record Window(long epochSecond, AtomicInteger counter) {
    }
}
