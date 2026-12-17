package com.techzone.payment.infrastructure.client;

import com.techzone.payment.domain.model.OrderPaymentView;
import com.techzone.payment.domain.model.PaymentCaptureOutcome;
import com.techzone.payment.domain.port.OrderPaymentPort;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public class HttpOrderPaymentClient implements OrderPaymentPort {

    private final RestClient restClient;
    private final String internalToken;
    private final ObjectMapper objectMapper;

    public HttpOrderPaymentClient(
            RestClient.Builder builder,
            String baseUrl,
            String internalToken,
            ObjectMapper objectMapper
    ) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.internalToken = internalToken == null ? "" : internalToken;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<OrderPaymentView> findOrderForPayment(Long orderId, Long customerId, String accessToken) {
        StringBuilder uri = new StringBuilder("/api/orders/v1/internal/orders/").append(orderId)
                .append("/payment-view");
        boolean first = true;
        if (customerId != null) {
            uri.append(first ? '?' : '&').append("customerId=").append(customerId);
            first = false;
        }
        if (accessToken != null && !accessToken.isBlank()) {
            uri.append(first ? '?' : '&').append("accessToken=").append(accessToken);
        }
        return fetch(uri.toString());
    }

    @Override
    public Optional<OrderPaymentView> findOrderForPaymentLookup(Long orderId) {
        return fetch("/api/orders/v1/internal/orders/" + orderId + "/payment-view");
    }

    @Override
    public PaymentCaptureOutcome capture(
            Long orderId,
            Long paymentTransactionId,
            Instant providerPaidAt,
            boolean previouslyRefundRequired
    ) {
        Map<String, Object> body = new HashMap<>();
        body.put("paymentTransactionId", paymentTransactionId);
        body.put("providerPaidAt", providerPaidAt == null ? null : providerPaidAt.toString());
        body.put("previouslyRefundRequired", previouslyRefundRequired);
        String raw = restClient.post()
                .uri("/api/orders/v1/internal/orders/{id}/payment-capture", orderId)
                .header("X-Internal-Token", internalToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);
        try {
            JsonNode node = objectMapper.readTree(raw == null ? "{}" : raw);
            String disposition = node.path("disposition").asString("UNKNOWN");
            return new PaymentCaptureOutcome(disposition);
        } catch (Exception e) {
            throw new IllegalStateException("Không thể đọc kết quả capture từ Order service", e);
        }
    }

    private Optional<OrderPaymentView> fetch(String uri) {
        try {
            String raw = restClient.get()
                    .uri(uri)
                    .header("X-Internal-Token", internalToken)
                    .retrieve()
                    .body(String.class);
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            JsonNode node = objectMapper.readTree(raw);
            String deadline = node.path("paymentDeadlineAt").isNull()
                    ? null
                    : node.path("paymentDeadlineAt").asString(null);
            return Optional.of(new OrderPaymentView(
                    node.path("id").asLong(),
                    node.hasNonNull("customerId") ? node.path("customerId").asLong() : null,
                    node.path("status").asString(null),
                    node.path("paymentMethod").asString(null),
                    node.path("total").asLong(),
                    deadline == null || deadline.isBlank() ? null : Instant.parse(deadline)
            ));
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 404) {
                return Optional.empty();
            }
            throw e;
        } catch (Exception e) {
            if (e instanceof RuntimeException runtime && !(e instanceof IllegalArgumentException)) {
                throw runtime;
            }
            throw new IllegalStateException("Không thể đọc đơn hàng từ Order service", e);
        }
    }
}
