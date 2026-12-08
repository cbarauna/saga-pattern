package com.saga.camel.notification.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Evento publicado pelo order-service. Os campos de pagamento só vêm em
 * order.payment-action-required; o motivo de uma recusa nunca vem.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderEvent(
        String eventId,
        String type,
        Instant occurredAt,
        String dedupeKey,
        String orderId,
        String customerEmail,
        String productId,
        int quantity,
        BigDecimal amount,
        String status,
        Integer paymentAttempt,
        String paymentMethodUrl,
        Instant paymentMethodDeadline
) {
}
