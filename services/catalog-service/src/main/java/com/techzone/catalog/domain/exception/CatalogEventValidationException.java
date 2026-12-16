package com.techzone.catalog.domain.exception;

/** Fatal event error: the envelope is invalid and must not be projected. */
public class CatalogEventValidationException extends RuntimeException {

    private final String eventId;
    private final String eventType;
    private final String payloadHash;
    private final String correlationId;

    public CatalogEventValidationException(
            String eventId,
            String eventType,
            String payloadHash,
            String correlationId,
            String reason
    ) {
        super(reason);
        this.eventId = eventId;
        this.eventType = eventType;
        this.payloadHash = payloadHash;
        this.correlationId = correlationId;
    }

    public String eventId() {
        return eventId;
    }

    public String eventType() {
        return eventType;
    }

    public String payloadHash() {
        return payloadHash;
    }

    public String correlationId() {
        return correlationId;
    }
}
