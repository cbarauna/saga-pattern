package com.saga.camel.notification;

import com.saga.camel.notification.application.EmailSender;
import com.saga.camel.notification.domain.EmailMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.rabbitmq.listener.simple.retry.initial-interval=50ms"
})
@Import(NotificationFlowTest.Containers.class)
class NotificationFlowTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine");
        }

        @Bean
        @ServiceConnection
        RabbitMQContainer rabbit() {
            return new RabbitMQContainer("rabbitmq:4-management-alpine");
        }

        /** Guarda os e-mails em vez de enviar; pode falhar nas primeiras N tentativas. */
        @Bean
        @Primary
        RecordingEmailSender recordingEmailSender() {
            return new RecordingEmailSender();
        }
    }

    static class RecordingEmailSender implements EmailSender {
        final List<EmailMessage> sent = new CopyOnWriteArrayList<>();
        final AtomicInteger failuresLeft = new AtomicInteger();

        @Override
        public void send(EmailMessage message) {
            if (failuresLeft.getAndDecrement() > 0) {
                throw new IllegalStateException("SMTP indisponível");
            }
            sent.add(message);
        }
    }

    @Autowired
    RabbitTemplate rabbit;

    @Autowired
    RecordingEmailSender emails;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void reset() {
        emails.sent.clear();
        emails.failuresLeft.set(0);
    }

    @Test
    void sendsOneEmailPerEventEvenWhenTheEventArrivesTwice() {
        publish(event("n1", "order.received", "ana@customers.example"));
        publish(event("n1", "order.received", "ana@customers.example"));
        publish(event("n1", "order.confirmed", "ana@customers.example"));

        await(() -> emails.sent.size() == 2);
        sleep(500);
        assertEquals(2, emails.sent.size());
        assertEquals(List.of("SENT", "SENT"), statuses("n1"));
    }

    @Test
    void retriesWhenTheMailServerFails() {
        emails.failuresLeft.set(2);

        publish(event("n2", "order.cancelled", "bia@customers.example"));

        await(() -> emails.sent.size() == 1);
        assertEquals("Pedido n2 cancelado", emails.sent.get(0).subject());
        assertEquals(List.of("SENT"), statuses("n2"));
    }

    @Test
    void eventWithoutCustomerEmailIsRecordedAsSkipped() {
        publish(event("n3", "order.received", null));

        await(() -> statuses("n3").equals(List.of("SKIPPED")));
        assertTrue(emails.sent.isEmpty());
    }

    @Test
    void invalidEventGoesToTheDeadLetterQueue() {
        rabbit.send("order.events", "order.received", message("not json"));

        await(() -> rabbit.receive("notification.order-events.dlq") != null);
    }

    private void publish(String json) {
        rabbit.send("order.events", typeOf(json), message(json));
    }

    private static Message message(String body) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        return new Message(body.getBytes(StandardCharsets.UTF_8), properties);
    }

    private static String typeOf(String json) {
        int start = json.indexOf("\"type\":\"") + 8;
        return json.substring(start, json.indexOf('"', start));
    }

    private static String event(String orderId, String type, String email) {
        return """
                {"eventId":"%s","type":"%s","occurredAt":"2026-12-08T00:00:00Z","dedupeKey":"%s:%s",
                 "orderId":"%s","customerEmail":%s,"productId":"PS5","quantity":1,"amount":100.00,
                 "status":"PENDING"}""".formatted(UUID.randomUUID(), type, orderId, type, orderId,
                email == null ? "null" : "\"" + email + "\"");
    }

    private List<String> statuses(String orderId) {
        return jdbc.sql("SELECT status FROM notifications WHERE order_id = :id ORDER BY created_at")
                .param("id", orderId).query(String.class).list();
    }

    private static void await(BooleanSupplier condition) {
        long deadline = System.currentTimeMillis() + 15_000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("condição não atingida em 15 s");
            }
            sleep(100);
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
