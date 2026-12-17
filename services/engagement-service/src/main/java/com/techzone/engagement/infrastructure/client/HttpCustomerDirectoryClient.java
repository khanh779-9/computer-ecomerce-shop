package com.techzone.engagement.infrastructure.client;

import com.techzone.engagement.domain.model.CustomerSnapshot;
import com.techzone.engagement.domain.port.CustomerDirectoryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Optional;

/** Service-to-service adapter over identity-service internal endpoints. */
@Component
public class HttpCustomerDirectoryClient implements CustomerDirectoryPort {

    private static final String INTERNAL_HEADER = "X-Internal-Token";

    private final RestClient client;
    private final String internalToken;

    public HttpCustomerDirectoryClient(
            @Value("${techzone.engagement.identity-base-url:http://localhost:8082}") String baseUrl,
            @Value("${techzone.engagement.internal-api-key:}") String internalToken
    ) {
        this.client = RestClient.create(baseUrl);
        this.internalToken = internalToken == null ? "" : internalToken;
    }

    @Override
    public Optional<CustomerSnapshot> findById(Long customerId) {
        if (customerId == null) {
            return Optional.empty();
        }
        try {
            CustomerDto dto = client.get()
                    .uri("/api/identity/v1/internal/customers/{id}", customerId)
                    .header(INTERNAL_HEADER, internalToken)
                    .retrieve()
                    .body(CustomerDto.class);
            return Optional.ofNullable(dto).map(CustomerDto::toSnapshot);
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<CustomerSnapshot> findByEmail(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        try {
            CustomerDto dto = client.get()
                    .uri(uri -> uri.path("/api/identity/v1/internal/customers/by-email")
                            .queryParam("email", email).build())
                    .header(INTERNAL_HEADER, internalToken)
                    .retrieve()
                    .body(CustomerDto.class);
            return Optional.ofNullable(dto).map(CustomerDto::toSnapshot);
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    @Override
    public void awardPoints(Long customerId, int delta) {
        client.post()
                .uri("/api/identity/v1/internal/customers/{id}/points", customerId)
                .header(INTERNAL_HEADER, internalToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("delta", delta))
                .retrieve()
                .toBodilessEntity();
    }

    private record CustomerDto(
            Long id,
            String email,
            String fullName,
            String phone,
            String avatar,
            Integer points
    ) {
        CustomerSnapshot toSnapshot() {
            return new CustomerSnapshot(
                    id,
                    fullName,
                    email,
                    phone,
                    avatar,
                    points == null ? 0 : points);
        }
    }
}
