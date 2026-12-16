package com.techzone.computer.modules.outbox.service;

import com.techzone.computer.modules.outbox.entity.OutboxEvent;

/** Publishes an external outbox event to the configured message broker. */
public interface ExternalEventPublisher {

    void publish(OutboxEvent event);
}
