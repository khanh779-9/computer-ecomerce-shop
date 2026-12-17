package com.techzone.catalog.infrastructure.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Relays pending Catalog outbox rows to RabbitMQ with bounded retry backoff. */
@Component
@ConditionalOnProperty(
        prefix = "techzone.messaging.catalog",
        name = "publisher-enabled",
        havingValue = "true"
)
public class CatalogOutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(CatalogOutboxRelay.class);

    private final JdbcTemplate jdbcTemplate;
    private final RabbitTemplate rabbitTemplate;
    private final String exchange;

    public CatalogOutboxRelay(
            JdbcTemplate jdbcTemplate,
            RabbitTemplate rabbitTemplate,
            @Value("${techzone.messaging.catalog.exchange:techzone.events}") String exchange
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = exchange;
    }

    @Scheduled(fixedDelayString = "${techzone.messaging.catalog.outbox-poll-ms:2000}")
    @Transactional
    public void relayPending() {
        List<OutboxRow> rows = jdbcTemplate.query("""
                SELECT id, event_id, routing_key, envelope_json
                  FROM catalog.outbox_events
                 WHERE status = 'PENDING'
                   AND next_attempt_at <= now()
                 ORDER BY id ASC
                 LIMIT 50
                   FOR UPDATE SKIP LOCKED
                """,
                (rs, rowNum) -> new OutboxRow(
                        rs.getLong("id"),
                        rs.getString("event_id"),
                        rs.getString("routing_key"),
                        rs.getString("envelope_json")));
        for (OutboxRow row : rows) {
            try {
                rabbitTemplate.convertAndSend(exchange, row.routingKey(), row.envelopeJson(), message -> {
                    message.getMessageProperties().setMessageId(row.eventId());
                    message.getMessageProperties().setContentType("application/json");
                    message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                    return message;
                });
                jdbcTemplate.update("""
                        UPDATE catalog.outbox_events
                           SET status = 'PUBLISHED', published_at = now(), attempts = attempts + 1,
                               last_error = NULL
                         WHERE id = ?
                        """, row.id());
            } catch (Exception e) {
                log.warn("Catalog outbox event {} publish failed: {}", row.eventId(), e.getMessage());
                jdbcTemplate.update("""
                        UPDATE catalog.outbox_events
                           SET attempts = attempts + 1,
                               last_error = ?,
                               next_attempt_at = now() + make_interval(
                                   secs => LEAST(60, GREATEST(1, attempts + 1) * 5))
                         WHERE id = ?
                        """, truncate(e.getMessage()), row.id());
            }
        }
    }

    private String truncate(String message) {
        if (message == null) {
            return null;
        }
        return message.length() > 1000 ? message.substring(0, 1000) : message;
    }

    private record OutboxRow(long id, String eventId, String routingKey, String envelopeJson) {
    }
}
