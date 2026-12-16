package com.techzone.computer.modules.outbox.messaging;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(
        prefix = "techzone.messaging.catalog-events",
        name = "enabled",
        havingValue = "true"
)
public class RabbitMessagingConfiguration {

    @Bean
    TopicExchange techzoneEventsExchange(
            @Value("${techzone.messaging.catalog-events.exchange:techzone.events}") String exchange
    ) {
        return ExchangeBuilder.topicExchange(exchange).durable(true).build();
    }
}
