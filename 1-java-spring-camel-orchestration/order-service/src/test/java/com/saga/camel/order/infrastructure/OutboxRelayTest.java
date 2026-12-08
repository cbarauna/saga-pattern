package com.saga.camel.order.infrastructure;

import com.saga.camel.order.PostgresTestcontainersConfiguration;
import com.saga.camel.order.ServiceStubs;
import com.saga.camel.order.application.CheckoutRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Eventos do pedido gravados no outbox e publicados no RabbitMQ pelo relay. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "saga.retry.initial-delay-ms=10",
        "order.payment-method.expiry-check-interval=1h",
        "order.outbox.relay-interval=1h"
})
@Import({PostgresTestcontainersConfiguration.class, OutboxRelayTest.Rabbit.class})
class OutboxRelayTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Rabbit {
        @Bean
        @ServiceConnection
        RabbitMQContainer rabbit() {
            return new RabbitMQContainer("rabbitmq:4-management-alpine");
        }
    }

    private static final ServiceStubs STUBS = new ServiceStubs();

    @Autowired
    OrderController controller;

    @Autowired
    OutboxRelay relay;

    @Autowired
    RabbitTemplate rabbit;

    @Autowired
    AmqpAdmin admin;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    @DynamicPropertySource
    static void serviceUrls(DynamicPropertyRegistry registry) {
        registry.add("inventory.service.url", STUBS::baseUrl);
        registry.add("payment.service.url", STUBS::baseUrl);
        registry.add("risk.service.url", STUBS::baseUrl);
    }

    @AfterAll
    static void stopStubs() {
        STUBS.stop();
    }

    @Test
    void declinedThenConfirmedOrderPublishesItsEventsInOrder() {
        Queue queue = new Queue("test.order-events", true, false, false);
        admin.declareQueue(queue);
        admin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange("order.events")).with("order.#"));
        STUBS.respond("/payments/charge", 422, 200);

        var declined = controller.checkout(new CheckoutRequest("e1", "PS5", 1, new BigDecimal("100.00"),
                false, false, false, null, "ana@customers.example")).getBody();
        String token = declined.paymentMethodUrl().substring(declined.paymentMethodUrl().indexOf("token=") + 6);
        controller.changePaymentMethod("e1", token,
                new com.saga.camel.order.application.PaymentMethodRequest("PIX", null, null, null, null));

        relay.relay();

        List<Message> messages = new ArrayList<>();
        for (Message m; (m = rabbit.receive(queue.getName(), 2_000)) != null; ) {
            messages.add(m);
        }
        assertEquals(List.of("order.received", "order.payment-action-required", "order.confirmed"),
                messages.stream().map(m -> m.getMessageProperties().getType()).toList());

        Message action = messages.get(1);
        String body = new String(action.getBody(), StandardCharsets.UTF_8);
        Map<?, ?> event = json.readValue(body, Map.class);
        assertEquals(declined.paymentMethodUrl(), event.get("paymentMethodUrl"));
        assertEquals("e1:order.payment-action-required:1", event.get("dedupeKey"));
        assertEquals("ana@customers.example", event.get("customerEmail"));
        assertFalse(body.toLowerCase().contains("declin") || body.toLowerCase().contains("risk"), body);
        assertEquals("orderId=e1", action.getMessageProperties().getHeader("baggage"));
        assertNotNull(action.getMessageProperties().getMessageId());

        assertEquals(0, jdbc.sql("SELECT count(*) FROM outbox_events WHERE published_at IS NULL")
                .query(Integer.class).single());
    }
}
