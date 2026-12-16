package com.techzone.computer.modules.product;

import com.techzone.computer.modules.outbox.entity.OutboxDeliveryScope;
import com.techzone.computer.modules.outbox.service.OutboxService;
import com.techzone.computer.modules.product.entity.Product;
import com.techzone.computer.modules.product.event.CatalogProductEventPublisher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class CatalogProductEventPublisherTest {

    @Mock
    private OutboxService outboxService;

    @Test
    void eventIdIsDeterministicForProductVersionAndCarriesFullSnapshot() {
        CatalogProductEventPublisher publisher = new CatalogProductEventPublisher(outboxService);
        Product product = Product.builder()
                .id(42L)
                .sku("SKU-42")
                .name("Laptop")
                .brand("TechZone")
                .category("Laptop")
                .price(100000L)
                .oldPrice(120000L)
                .rating(5.0d)
                .reviewCount(2)
                .sold(3)
                .stock(7)
                .art("laptop")
                .tint("#fff")
                .imageUrl("/images/products/laptop.svg")
                .description("Description")
                .categoryId(8L)
                .specifications("{}")
                .warrantyMonths(12)
                .active(true)
                .createdAt(Instant.parse("2026-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2026-01-02T00:00:00Z"))
                .catalogVersion(3L)
                .build();

        publisher.publish(product, "UPSERT");

        ArgumentCaptor<String> eventKey = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> eventType = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Integer> eventVersion = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<String> routingKey = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(outboxService).enqueueExternal(
                eventKey.capture(),
                org.mockito.ArgumentMatchers.eq("Product"),
                org.mockito.ArgumentMatchers.eq("42"),
                eventType.capture(),
                eventVersion.capture(),
                routingKey.capture(),
                payload.capture());

        assertEquals("catalog-product-42-v3", eventKey.getValue());
        assertEquals(CatalogProductEventPublisher.EVENT_TYPE, eventType.getValue());
        assertEquals(CatalogProductEventPublisher.EVENT_VERSION, eventVersion.getValue());
        assertEquals(CatalogProductEventPublisher.ROUTING_KEY, routingKey.getValue());
        assertEquals(42L, payload.getValue().get("productId"));
        assertEquals(3L, payload.getValue().get("catalogVersion"));
        assertTrue(payload.getValue().containsKey("specifications"));
    }
}
