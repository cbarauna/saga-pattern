package com.saga.camel.notification.infrastructure;

import com.saga.camel.notification.application.NotificationService;
import com.saga.camel.notification.domain.OrderEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
class OrderEventsListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventsListener.class);

    private final NotificationService service;
    private final JsonMapper json;

    OrderEventsListener(NotificationService service, JsonMapper json) {
        this.service = service;
        this.json = json;
    }

    @RabbitListener(queues = NotificationConfig.QUEUE)
    void onOrderEvent(Message message) {
        OrderEvent event;
        try {
            event = json.readValue(message.getBody(), OrderEvent.class);
        } catch (JacksonException ex) {
            // Mensagem inválida não melhora com retry: vai direto para a DLQ.
            log.error("Evento inválido descartado para a DLQ (messageId {}): {}",
                    message.getMessageProperties().getMessageId(), ex.getOriginalMessage());
            throw new AmqpRejectAndDontRequeueException("Invalid order event", ex);
        }
        if (event.dedupeKey() == null || event.orderId() == null || event.type() == null) {
            log.error("Evento sem dedupeKey, orderId ou type descartado para a DLQ (messageId {})",
                    message.getMessageProperties().getMessageId());
            throw new AmqpRejectAndDontRequeueException("Incomplete order event");
        }
        log.info("Evento {} recebido para o pedido {}", event.type(), event.orderId());
        service.handle(event);
    }
}
