package com.techzone.gateway.filter;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

final class GatewayErrorResponses {

    private GatewayErrorResponses() {
    }

    static Mono<Void> write(ServerWebExchange exchange, HttpStatus status, String code, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String correlationId = response.getHeaders().getFirst(CorrelationIdWebFilter.HEADER_NAME);
        String body = "{\"status\":" + status.value()
                + ",\"error\":\"" + code + "\""
                + ",\"message\":\"" + message + "\""
                + (correlationId == null ? "" : ",\"correlationId\":\"" + correlationId + "\"")
                + "}";
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }
}
