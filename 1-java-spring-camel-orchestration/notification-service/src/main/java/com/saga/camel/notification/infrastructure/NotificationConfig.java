package com.saga.camel.notification.infrastructure;

import com.saga.camel.notification.domain.NotificationComposer;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class NotificationConfig {

    static final String ORDER_EVENTS_EXCHANGE = "order.events";
    static final String QUEUE = "notification.order-events";
    static final String DEAD_LETTER_EXCHANGE = "notification.order-events.dlx";
    static final String DEAD_LETTER_QUEUE = "notification.order-events.dlq";

    @Bean
    NotificationComposer notificationComposer(NotificationSettings settings) {
        return new NotificationComposer(settings.timeZone());
    }

    /**
     * Fila própria do serviço ligada a todos os eventos do pedido. O que esgota as
     * tentativas (ou não é um evento válido) vai para a DLQ, para análise manual.
     */
    @Bean
    Declarables orderEventsTopology() {
        TopicExchange events = ExchangeBuilder.topicExchange(ORDER_EVENTS_EXCHANGE).durable(true).build();
        FanoutExchange deadLetters = ExchangeBuilder.fanoutExchange(DEAD_LETTER_EXCHANGE).durable(true).build();
        Queue queue = QueueBuilder.durable(QUEUE).deadLetterExchange(DEAD_LETTER_EXCHANGE).build();
        Queue deadLetterQueue = QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
        Binding binding = BindingBuilder.bind(queue).to(events).with("order.#");
        Binding deadLetterBinding = BindingBuilder.bind(deadLetterQueue).to(deadLetters);
        return new Declarables(events, deadLetters, queue, deadLetterQueue, binding, deadLetterBinding);
    }
}
