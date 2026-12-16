package com.techzone.catalog.infrastructure.config;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.interceptor.RetryInterceptorBuilder;
import org.springframework.retry.policy.SimpleRetryPolicy;

import java.util.HashMap;
import java.util.Map;

/** Durable RabbitMQ topology and bounded listener retry policy. */
@Configuration
@ConditionalOnProperty(
        prefix = "techzone.messaging.catalog",
        name = "enabled",
        havingValue = "true"
)
public class CatalogMessagingConfiguration {

    @Bean
    TopicExchange catalogEventsExchange(
            @Value("${techzone.messaging.catalog.exchange:techzone.events}") String exchange
    ) {
        return ExchangeBuilder.topicExchange(exchange).durable(true).build();
    }

    @Bean
    DirectExchange catalogEventsDeadLetterExchange(
            @Value("${techzone.messaging.catalog.dead-letter-exchange:techzone.events.dlx}") String exchange
    ) {
        return ExchangeBuilder.directExchange(exchange).durable(true).build();
    }

    @Bean
    Queue catalogEventsQueue(
            @Value("${techzone.messaging.catalog.queue:catalog.product-events.v1}") String queue,
            @Value("${techzone.messaging.catalog.dead-letter-exchange:techzone.events.dlx}") String deadLetterExchange,
            @Value("${techzone.messaging.catalog.dead-letter-routing-key:catalog.product-events.v1.dead}") String deadLetterRoutingKey
    ) {
        return QueueBuilder.durable(queue)
                .withArgument("x-dead-letter-exchange", deadLetterExchange)
                .withArgument("x-dead-letter-routing-key", deadLetterRoutingKey)
                .build();
    }

    @Bean
    Queue catalogEventsDeadLetterQueue(
            @Value("${techzone.messaging.catalog.dead-letter-queue:catalog.product-events.v1.dlq}") String queue
    ) {
        return QueueBuilder.durable(queue).build();
    }

    @Bean
    Binding catalogEventsBinding(
            Queue catalogEventsQueue,
            TopicExchange catalogEventsExchange,
            @Value("${techzone.messaging.catalog.routing-key:catalog.product.changed}") String routingKey
    ) {
        return BindingBuilder.bind(catalogEventsQueue)
                .to(catalogEventsExchange)
                .with(routingKey);
    }

    @Bean
    Binding catalogEventsDeadLetterBinding(
            Queue catalogEventsDeadLetterQueue,
            DirectExchange catalogEventsDeadLetterExchange,
            @Value("${techzone.messaging.catalog.dead-letter-routing-key:catalog.product-events.v1.dead}") String routingKey
    ) {
        return BindingBuilder.bind(catalogEventsDeadLetterQueue)
                .to(catalogEventsDeadLetterExchange)
                .with(routingKey);
    }

    @Bean
    SimpleRabbitListenerContainerFactory catalogRabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            @Value("${techzone.messaging.catalog.retry-max-attempts:5}") int retryMaxAttempts,
            @Value("${techzone.messaging.catalog.retry-initial-interval-ms:500}") long retryInitialIntervalMs,
            @Value("${techzone.messaging.catalog.retry-multiplier:2.0}") double retryMultiplier,
            @Value("${techzone.messaging.catalog.retry-max-interval-ms:5000}") long retryMaxIntervalMs,
            @Value("${techzone.messaging.catalog.consumer-concurrency:1-4}") String consumerConcurrency
    ) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);

        Map<Class<? extends Throwable>, Boolean> retryableExceptions = new HashMap<>();
        retryableExceptions.put(AmqpRejectAndDontRequeueException.class, false);
        SimpleRetryPolicy retryPolicy = new SimpleRetryPolicy(
                Math.max(1, retryMaxAttempts),
                retryableExceptions,
                true
        );

        factory.setAdviceChain(RetryInterceptorBuilder.stateless()
                .retryPolicy(retryPolicy)
                .backOffOptions(
                        Math.max(1, retryInitialIntervalMs),
                        Math.max(1.0, retryMultiplier),
                        Math.max(1, retryMaxIntervalMs))
                .recoverer((arguments, cause) -> {
                    throw new AmqpRejectAndDontRequeueException(
                            "Catalog listener retries exhausted", cause);
                })
                .build());
        factory.setDefaultRequeueRejected(false);

        int[] concurrency = parseConcurrency(consumerConcurrency);
        factory.setConcurrentConsumers(concurrency[0]);
        factory.setMaxConcurrentConsumers(concurrency[1]);
        return factory;
    }

    private int[] parseConcurrency(String value) {
        if (value == null || value.isBlank()) {
            return new int[]{1, 1};
        }
        String normalized = value.trim();
        int separator = normalized.indexOf('-');
        try {
            int minimum = Integer.parseInt(
                    separator < 0 ? normalized : normalized.substring(0, separator));
            int maximum = separator < 0
                    ? minimum
                    : Integer.parseInt(normalized.substring(separator + 1));
            if (minimum < 1 || maximum < minimum) {
                throw new IllegalArgumentException(
                        "Catalog consumer concurrency không hợp lệ: " + value);
            }
            return new int[]{minimum, maximum};
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "Catalog consumer concurrency không hợp lệ: " + value, e);
        }
    }
}
