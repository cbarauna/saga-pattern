package com.saga.camel.order.infrastructure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Publica no RabbitMQ os eventos pendentes do outbox, em ordem de criação.
 *
 * <p>Cada evento só é marcado como publicado depois da confirmação do broker
 * (publisher confirms). Se o broker cair no meio, os restantes ficam para a
 * próxima rodada; um evento pode chegar duas vezes, e o consumidor descarta a
 * duplicata pelo {@code dedupeKey}. O {@code FOR UPDATE SKIP LOCKED} deixa várias
 * réplicas rodarem o relay sem publicar o mesmo lote em paralelo.
 */
@Component
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final Duration CONFIRM_TIMEOUT = Duration.ofSeconds(5);

    private final JdbcClient jdbc;
    private final RabbitTemplate rabbit;
    private final TransactionTemplate transaction;
    private volatile boolean brokerDown;

    OutboxRelay(JdbcClient jdbc, RabbitTemplate rabbit, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
        this.transaction = transaction;
    }

    private record PendingEvent(UUID eventId, String orderId, String type, String payload, String traceparent) {
    }

    @Scheduled(fixedDelayString = "${order.outbox.relay-interval:1s}",
            initialDelayString = "${order.outbox.relay-interval:1s}")
    void relay() {
        transaction.executeWithoutResult(status -> {
            List<PendingEvent> batch = jdbc.sql("""
                            SELECT event_id, order_id, type, payload::text AS payload, traceparent
                              FROM outbox_events
                             WHERE published_at IS NULL
                             ORDER BY created_at
                             LIMIT 50
                             FOR UPDATE SKIP LOCKED
                            """)
                    .query((rs, n) -> new PendingEvent(rs.getObject("event_id", UUID.class), rs.getString("order_id"),
                            rs.getString("type"), rs.getString("payload"), rs.getString("traceparent")))
                    .list();
            for (PendingEvent event : batch) {
                try {
                    publish(event);
                } catch (RuntimeException ex) {
                    if (!brokerDown) {
                        log.warn("RabbitMQ indisponível; {} evento(s) aguardam no outbox: {}",
                                batch.size() - batch.indexOf(event), ex.getMessage());
                    }
                    brokerDown = true;
                    return;
                }
                jdbc.sql("UPDATE outbox_events SET published_at = now() WHERE event_id = :id")
                        .param("id", event.eventId())
                        .update();
                if (brokerDown) {
                    log.info("RabbitMQ de volta; publicando os eventos pendentes do outbox");
                    brokerDown = false;
                }
            }
        });
    }

    private void publish(PendingEvent event) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setContentEncoding(StandardCharsets.UTF_8.name());
        properties.setMessageId(event.eventId().toString());
        properties.setType(event.type());
        // Continua o trace do pedido no consumidor e leva o orderId como baggage.
        properties.setHeader("baggage", "orderId=" + event.orderId());
        if (event.traceparent() != null) {
            properties.setHeader("traceparent", event.traceparent());
        }
        Message built = new Message(event.payload().getBytes(StandardCharsets.UTF_8), properties);
        rabbit.invoke(ops -> {
            ops.send(OrderEventsRabbitConfig.ORDER_EVENTS_EXCHANGE, event.type(), built);
            ops.waitForConfirmsOrDie(CONFIRM_TIMEOUT.toMillis());
            return null;
        });
    }
}
