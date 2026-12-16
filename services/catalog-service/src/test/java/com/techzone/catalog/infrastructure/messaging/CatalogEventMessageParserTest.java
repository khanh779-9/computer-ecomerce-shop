package com.techzone.catalog.infrastructure.messaging;

import com.techzone.catalog.domain.exception.CatalogEventValidationException;
import com.techzone.catalog.support.CatalogEventFixture;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CatalogEventMessageParserTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final CatalogEventMessageParser parser = new CatalogEventMessageParser(
            objectMapper,
            new CatalogPayloadCanonicalizer()
    );

    @Test
    void parsesVersionedProductEvent() {
        var event = CatalogEventFixture.event(
                objectMapper, 42L, "catalog-product-42-v1", 1, "Laptop", "UPSERT");

        var parsed = parser.parse(CatalogEventFixture.envelopeJson(objectMapper, event));

        assertEquals(event.eventId(), parsed.eventId());
        assertEquals(event.payloadHash(), parsed.payloadHash());
        assertEquals(event.canonicalPayload(), parsed.canonicalPayload());
        assertEquals(42L, parsed.product().id());
        assertEquals(1L, parsed.product().catalogVersion());
    }

    @Test
    void rejectsPayloadWhoseDeclaredHashDoesNotMatchContent() {
        var event = CatalogEventFixture.event(
                objectMapper, 42L, "catalog-product-42-v1", 1, "Laptop", "UPSERT");
        String envelope = CatalogEventFixture.envelopeJson(objectMapper, event)
                .replace(event.payloadHash(), "0".repeat(64));

        assertThrows(
                CatalogEventValidationException.class,
                () -> parser.parse(envelope)
        );
    }
}
