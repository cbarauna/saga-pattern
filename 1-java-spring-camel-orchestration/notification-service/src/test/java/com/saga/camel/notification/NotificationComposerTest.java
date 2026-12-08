package com.saga.camel.notification;

import com.saga.camel.notification.domain.EmailMessage;
import com.saga.camel.notification.domain.NotificationComposer;
import com.saga.camel.notification.domain.OrderEvent;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotificationComposerTest {

    private final NotificationComposer composer = new NotificationComposer(ZoneId.of("America/Sao_Paulo"));

    @Test
    void paymentActionRequiredCarriesTheLinkAndNeverTheReason() {
        EmailMessage email = composer.compose(event("order.payment-action-required")).orElseThrow();

        assertEquals("ana@customers.example", email.to());
        assertEquals("Pedido o1: escolha outra forma de pagamento", email.subject());
        assertTrue(email.body().contains("https://shop.example/orders/o1/payment-method?token=abc"));
        assertTrue(email.body().contains("07/12/2026 às 21:15"), email.body());
        String lower = email.body().toLowerCase();
        assertFalse(lower.contains("risco") || lower.contains("risk") || lower.contains("recusad"), email.body());
    }

    @Test
    void eachOrderEventHasItsOwnMessage() {
        assertEquals("Recebemos seu pedido o1", composer.compose(event("order.received")).orElseThrow().subject());
        assertEquals("Pedido o1 confirmado", composer.compose(event("order.confirmed")).orElseThrow().subject());
        assertEquals("Pedido o1 cancelado", composer.compose(event("order.cancelled")).orElseThrow().subject());
        assertTrue(composer.compose(event("order.received")).orElseThrow().body().contains("R$"));
        assertTrue(composer.compose(event("order.unknown")).isEmpty());
    }

    static OrderEvent event(String type) {
        return new OrderEvent("00000000-0000-0000-0000-000000000001", type, Instant.parse("2026-12-08T00:00:00Z"),
                "o1:" + type, "o1", "ana@customers.example", "PS5", 1, new BigDecimal("100.00"), "PENDING", 1,
                "https://shop.example/orders/o1/payment-method?token=abc", Instant.parse("2026-12-08T00:15:00Z"));
    }
}
