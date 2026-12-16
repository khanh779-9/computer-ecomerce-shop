package com.techzone.catalog.application;

import com.techzone.catalog.domain.exception.CatalogEventValidationException;
import com.techzone.catalog.domain.model.CatalogProductChangedEvent;
import com.techzone.catalog.domain.model.CatalogProjectionResult;
import com.techzone.catalog.domain.repository.CatalogProductProjectionRepository;
import com.techzone.catalog.support.CatalogEventFixture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogProductEventHandlerTest {

    @Mock
    private CatalogProductProjectionRepository projectionRepository;

    @Test
    void validEventDelegatesToProjectionPort() {
        CatalogProductChangedEvent event = CatalogEventFixture.event(
                new ObjectMapper(), 42L, "catalog-product-42-v1", 1, "Laptop", "UPSERT");
        when(projectionRepository.apply(event)).thenReturn(CatalogProjectionResult.APPLIED);

        CatalogProductEventHandler handler = new CatalogProductEventHandler(projectionRepository);

        assertEquals(CatalogProjectionResult.APPLIED, handler.handle(event));
    }

    @Test
    void unsupportedEventTypeIsRejectedWithoutProjection() {
        CatalogProductChangedEvent valid = CatalogEventFixture.event(
                new ObjectMapper(), 42L, "catalog-product-42-v1", 1, "Laptop", "UPSERT");
        CatalogProductChangedEvent unsupported = new CatalogProductChangedEvent(
                valid.eventId(),
                "catalog.product.unsupported",
                valid.eventVersion(),
                valid.occurredAt(),
                valid.aggregateType(),
                valid.aggregateId(),
                valid.correlationId(),
                valid.payloadHash(),
                valid.canonicalPayload(),
                valid.operation(),
                valid.product()
        );
        CatalogProductEventHandler handler = new CatalogProductEventHandler(projectionRepository);

        assertThrows(
                CatalogEventValidationException.class,
                () -> handler.handle(unsupported)
        );
        verifyNoInteractions(projectionRepository);
    }

    @Test
    void mismatchedPayloadHashIsRejectedWithoutProjection() {
        CatalogProductChangedEvent valid = CatalogEventFixture.event(
                new ObjectMapper(), 42L, "catalog-product-42-v1", 1, "Laptop", "UPSERT");
        CatalogProductChangedEvent corrupted = new CatalogProductChangedEvent(
                valid.eventId(),
                valid.eventType(),
                valid.eventVersion(),
                valid.occurredAt(),
                valid.aggregateType(),
                valid.aggregateId(),
                valid.correlationId(),
                "0".repeat(64),
                valid.canonicalPayload(),
                valid.operation(),
                valid.product()
        );
        CatalogProductEventHandler handler = new CatalogProductEventHandler(projectionRepository);

        assertThrows(
                CatalogEventValidationException.class,
                () -> handler.handle(corrupted)
        );
        verifyNoInteractions(projectionRepository);
    }
}
