package com.techzone.catalog.infrastructure.messaging;

import com.techzone.catalog.application.CatalogProductEventHandler;
import com.techzone.catalog.domain.exception.CatalogEventValidationException;
import com.techzone.catalog.domain.model.CatalogProductChangedEvent;
import com.techzone.catalog.domain.model.CatalogProjectionResult;
import com.techzone.catalog.domain.repository.CatalogEventAuditRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/** RabbitMQ adapter for the Catalog product event use case. */
@Slf4j
@Component
@ConditionalOnProperty(
        prefix = "techzone.messaging.catalog",
        name = "enabled",
        havingValue = "true"
)
public class CatalogProductEventListener {

    private static final String MDC_KEY = "correlationId";

    private final CatalogEventMessageParser parser;
    private final CatalogProductEventHandler eventHandler;
    private final CatalogEventAuditRepository auditRepository;
    private final MeterRegistry meterRegistry;

    public CatalogProductEventListener(
            CatalogEventMessageParser parser,
            CatalogProductEventHandler eventHandler,
            CatalogEventAuditRepository auditRepository,
            MeterRegistry meterRegistry
    ) {
        this.parser = parser;
        this.eventHandler = eventHandler;
        this.auditRepository = auditRepository;
        this.meterRegistry = meterRegistry;
    }

    @RabbitListener(
            queues = "${techzone.messaging.catalog.queue:catalog.product-events.v1}",
            containerFactory = "catalogRabbitListenerContainerFactory"
    )
    public void consume(Message message) {
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        CatalogProductChangedEvent event = null;
        try {
            event = parser.parse(body);
            if (event.correlationId() != null) {
                MDC.put(MDC_KEY, event.correlationId());
            }

            CatalogProjectionResult result = eventHandler.handle(event);
            meterRegistry.counter("techzone.catalog.events", "result", result.name()).increment();
            if (result == CatalogProjectionResult.CONFLICT) {
                throw new AmqpRejectAndDontRequeueException(
                        "Catalog event semantic conflict: " + event.eventId());
            }
            log.info("Catalog event {} finished with result {}", event.eventId(), result);
        } catch (CatalogEventValidationException e) {
            String fallbackEventId = e.eventId() != null
                    ? e.eventId()
                    : fallbackEventId(message, body);
            auditRepository.recordRejection(
                    fallbackEventId,
                    e.eventType(),
                    e.payloadHash(),
                    e.correlationId(),
                    e.getMessage());
            meterRegistry.counter("techzone.catalog.events", "result", "REJECTED").increment();
            throw new AmqpRejectAndDontRequeueException(
                    "Invalid Catalog event: " + fallbackEventId, e);
        } catch (AmqpRejectAndDontRequeueException e) {
            throw e;
        } catch (Exception e) {
            if (event != null) {
                auditRepository.recordFailure(event, e.getMessage());
            }
            meterRegistry.counter("techzone.catalog.events", "result", "FAILED").increment();
            throw e;
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    private String fallbackEventId(Message message, String body) {
        String messageId = message.getMessageProperties().getMessageId();
        if (messageId != null && !messageId.isBlank()) {
            return messageId.length() > 160 ? messageId.substring(0, 160) : messageId;
        }
        return "invalid-" + CatalogPayloadCanonicalizer.sha256(body);
    }
}
