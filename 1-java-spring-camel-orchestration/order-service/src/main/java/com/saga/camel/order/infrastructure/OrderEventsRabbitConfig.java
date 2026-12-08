package com.saga.camel.order.infrastructure;

import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class OrderEventsRabbitConfig {

    /** Exchange dos eventos do pedido; a routing key é o tipo (order.received, order.confirmed...). */
    static final String ORDER_EVENTS_EXCHANGE = "order.events";

    @Bean
    TopicExchange orderEventsExchange() {
        return ExchangeBuilder.topicExchange(ORDER_EVENTS_EXCHANGE).durable(true).build();
    }
}
