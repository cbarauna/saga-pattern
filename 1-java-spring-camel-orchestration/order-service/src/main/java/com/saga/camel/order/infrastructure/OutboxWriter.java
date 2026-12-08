package com.saga.camel.order.infrastructure;

import com.saga.camel.order.domain.Order;
import com.saga.camel.order.domain.OrderEventType;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Grava eventos do pedido no outbox. Deve rodar dentro da transação que muda o
 * pedido (os métodos do {@link JdbcOrderRepository} são transacionais).
 *
 * <p>Contrato do evento (JSON): eventId, type, occurredAt, dedupeKey, orderId,
 * customerEmail, productId, quantity, amount, status e, só em
 * order.payment-action-required, paymentAttempt, paymentMethodUrl e
 * paymentMethodDeadline. O motivo de uma recusa nunca faz parte do evento.
 */
@Component
class OutboxWriter {

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final PaymentLinkSigner paymentLinks;
    private final Tracer tracer;
    private final Clock clock;

    OutboxWriter(JdbcClient jdbc, JsonMapper json, PaymentLinkSigner paymentLinks, Tracer tracer, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.paymentLinks = paymentLinks;
        this.tracer = tracer;
        this.clock = clock;
    }

    void append(Order order) {
        order.pullEvents().forEach(type -> append(order, type));
    }

    void append(Order order, OrderEventType type) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId.toString());
        payload.put("type", type.routingKey());
        payload.put("occurredAt", clock.instant().toString());
        payload.put("dedupeKey", dedupeKey(order, type));
        payload.put("orderId", order.getOrderId());
        payload.put("customerEmail", order.getCustomerEmail());
        payload.put("productId", order.getProductId());
        payload.put("quantity", order.getQuantity());
        payload.put("amount", order.getAmount());
        payload.put("status", order.getStatus().name());
        if (type == OrderEventType.PAYMENT_ACTION_REQUIRED) {
            payload.put("paymentAttempt", order.getPaymentAttempts());
            payload.put("paymentMethodUrl", paymentLinks.url(order));
            payload.put("paymentMethodDeadline", order.getPaymentMethodDeadline().toString());
        }
        jdbc.sql("""
                        INSERT INTO outbox_events (event_id, order_id, type, payload, traceparent)
                        VALUES (:eventId, :orderId, :type, CAST(:payload AS JSONB), :traceparent)
                        """)
                .param("eventId", eventId)
                .param("orderId", order.getOrderId())
                .param("type", type.routingKey())
                .param("payload", json.writeValueAsString(payload))
                .param("traceparent", traceparent())
                .update();
    }

    /**
     * Chave para o consumidor descartar duplicatas: um evento de cada tipo por pedido,
     * exceto a troca de pagamento, que pode acontecer uma vez por tentativa.
     */
    private static String dedupeKey(Order order, OrderEventType type) {
        String key = order.getOrderId() + ":" + type.routingKey();
        return type == OrderEventType.PAYMENT_ACTION_REQUIRED ? key + ":" + order.getPaymentAttempts() : key;
    }

    private String traceparent() {
        TraceContext context = tracer.currentTraceContext().context();
        if (context == null) {
            return null;
        }
        return "00-" + context.traceId() + "-" + context.spanId() + "-" + (Boolean.TRUE.equals(context.sampled()) ? "01" : "00");
    }
}
