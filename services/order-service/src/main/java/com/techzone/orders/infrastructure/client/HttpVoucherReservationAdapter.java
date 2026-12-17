package com.techzone.orders.infrastructure.client;

import com.techzone.orders.domain.model.VoucherReservation;
import com.techzone.orders.domain.port.VoucherReservationPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Calls the Commerce service's internal redemption contract. The shared key is
 * sent in X-Internal-Token; the gateway never exposes /internal/** routes.
 */
@Component
public class HttpVoucherReservationAdapter implements VoucherReservationPort {

    private final RestClient restClient;

    public HttpVoucherReservationAdapter(
            @Value("${techzone.commerce.base-url:http://localhost:8083}") String baseUrl,
            @Value("${techzone.commerce.internal-api-key:}") String internalApiKey
    ) {
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("X-Internal-Token", internalApiKey)
                .build();
    }

    @Override
    public VoucherReservation reserve(String code, long orderAmount, Long orderId, Long customerId) {
        try {
            ReserveResponse response = restClient.post()
                    .uri("/api/commerce/v1/internal/redemptions/reserve")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ReserveRequest(code, orderAmount, orderId, customerId))
                    .retrieve()
                    .body(ReserveResponse.class);
            if (response == null || !response.valid()) {
                throw new IllegalArgumentException(response == null || response.message() == null
                        ? "Mã giảm giá không hợp lệ"
                        : response.message());
            }
            return new VoucherReservation(
                    response.code(),
                    response.discountAmount() != null ? response.discountAmount() : 0L,
                    Boolean.TRUE.equals(response.isFreeShip()));
        } catch (RestClientResponseException e) {
            throw new IllegalArgumentException("Không thể giữ chỗ voucher: " + e.getStatusText());
        } catch (RestClientException e) {
            throw new IllegalStateException("Dịch vụ Commerce không khả dụng để giữ chỗ voucher");
        }
    }

    @Override
    public void markUsed(Long orderId) {
        post("/api/commerce/v1/internal/redemptions/{orderId}/used", orderId);
    }

    @Override
    public void release(Long orderId) {
        post("/api/commerce/v1/internal/redemptions/{orderId}/release", orderId);
    }

    private void post(String uri, Long orderId) {
        try {
            restClient.post().uri(uri, orderId).retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("Không thể cập nhật voucher của đơn hàng: " + e.getStatusText());
        } catch (RestClientException e) {
            throw new IllegalStateException("Dịch vụ Commerce không khả dụng để cập nhật voucher");
        }
    }

    private record ReserveRequest(String code, Long orderAmount, Long orderId, Long customerId) {
    }

    private record ReserveResponse(
            boolean valid,
            String code,
            String description,
            Long discountAmount,
            Boolean isFreeShip,
            String message
    ) {
    }
}
