package com.techzone.gateway.filter;

import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.regex.Pattern;

/** The monolith is no longer a fallback: unknown /api paths return 404. */
@Component
@Order(-900)
public class UnknownApiNotFoundWebFilter implements WebFilter {

    private static final Pattern KNOWN_API = Pattern.compile(
            "^/api/(auth|users|settings|identity|products|brands|manufacturers|catalog"
                    + "|cart|vouchers|commerce|orders|payment|warranty|notifications"
                    + "|reviews|wishlist|engagement)(/.*)?$");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().pathWithinApplication().value();
        if (path.startsWith("/api/") && !KNOWN_API.matcher(path).matches()) {
            return GatewayErrorResponses.write(
                    exchange, HttpStatus.NOT_FOUND, "NOT_FOUND", "Not found");
        }
        return chain.filter(exchange);
    }
}
