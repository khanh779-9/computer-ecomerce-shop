package com.techzone.computer.modules.outbox.entity;

public enum OutboxDeliveryScope {
    /** Processed by a handler inside the monolith. */
    INTERNAL,

    /** Published to RabbitMQ for another service. */
    EXTERNAL
}
