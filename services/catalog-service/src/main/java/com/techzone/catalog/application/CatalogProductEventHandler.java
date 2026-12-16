package com.techzone.catalog.application;

import com.techzone.catalog.domain.CatalogPayloadDigest;
import com.techzone.catalog.domain.exception.CatalogEventValidationException;
import com.techzone.catalog.domain.model.CatalogProductChangedEvent;
import com.techzone.catalog.domain.model.CatalogProjectionResult;
import com.techzone.catalog.domain.repository.CatalogProductProjectionRepository;

import java.util.Set;

/**
 * Application use case for consuming a Catalog product event. Framework and
 * broker concerns stay in infrastructure; this class only validates and
 * delegates the projection.
 */
public final class CatalogProductEventHandler {

    public static final String EVENT_TYPE = "catalog.product.changed";
    public static final int SUPPORTED_EVENT_VERSION = 1;

    private static final Set<String> SUPPORTED_OPERATIONS = Set.of(
            "UPSERT",
            "DEACTIVATE",
            "STOCK_CHANGED",
            "IMAGE_CHANGED",
            "REVIEW_CHANGED"
    );

    private final CatalogProductProjectionRepository projectionRepository;

    public CatalogProductEventHandler(CatalogProductProjectionRepository projectionRepository) {
        this.projectionRepository = projectionRepository;
    }

    public CatalogProjectionResult handle(CatalogProductChangedEvent event) {
        validate(event);
        return projectionRepository.apply(event);
    }

    private void validate(CatalogProductChangedEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("Catalog event không được để trống");
        }
        if (event.eventId().isBlank() || event.eventId().length() > 160) {
            throw invalid(event, "Catalog event ID không hợp lệ");
        }
        if (!EVENT_TYPE.equals(event.eventType())) {
            throw invalid(event, "Không hỗ trợ Catalog event type: " + event.eventType());
        }
        if (event.eventVersion() != SUPPORTED_EVENT_VERSION) {
            throw invalid(event, "Không hỗ trợ Catalog event version: " + event.eventVersion());
        }
        if (!"Product".equals(event.aggregateType())) {
            throw invalid(event, "Catalog aggregate type không hợp lệ: " + event.aggregateType());
        }
        if (!event.product().id().toString().equals(event.aggregateId())) {
            throw invalid(event, "Catalog aggregate ID không khớp với product ID");
        }
        if (!SUPPORTED_OPERATIONS.contains(event.operation())) {
            throw invalid(event, "Không hỗ trợ Catalog operation: " + event.operation());
        }
        if (!event.payloadHash().matches("[0-9a-f]{64}")) {
            throw invalid(event, "Catalog payload hash không hợp lệ");
        }
        if (!event.payloadHash().equals(CatalogPayloadDigest.sha256(event.canonicalPayload()))) {
            throw invalid(event, "Catalog payload hash không khớp với nội dung payload");
        }
        if (event.correlationId() != null && event.correlationId().length() > 128) {
            throw invalid(event, "Catalog correlation ID không hợp lệ");
        }
        if (event.product().catalogVersion() <= 0) {
            throw invalid(event, "Catalog event có catalogVersion không hợp lệ");
        }
    }

    private CatalogEventValidationException invalid(
            CatalogProductChangedEvent event,
            String reason
    ) {
        return new CatalogEventValidationException(
                event.eventId(),
                event.eventType(),
                event.payloadHash(),
                event.correlationId(),
                reason
        );
    }
}
