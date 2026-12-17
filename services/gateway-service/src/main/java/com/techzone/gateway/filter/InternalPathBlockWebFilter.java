package com.techzone.gateway.filter;

import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.regex.Pattern;

/** Internal service-to-service contracts must never be reachable through the edge. */
@Component
@Order(-1000)
public class InternalPathBlockWebFilter implements WebFilter {

    private static final Pattern INTERNAL_PATH = Pattern.compile(
            "^/api/(catalog|identity|commerce|orders|payment|engagement)/v1/internal(/.*)?$");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().pathWithinApplication().value();
        if (INTERNAL_PATH.matcher(path).matches()) {
            return GatewayErrorResponses.write(
                    exchange, HttpStatus.NOT_FOUND, "NOT_FOUND", "Not found");
        }
        return chain.filter(exchange);
    }
}
