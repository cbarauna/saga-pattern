package com.saga.camel.order.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.saga.camel.order.domain.OrderStatus;

import java.time.Instant;

/**
 * {@code paymentMethodUrl} e {@code paymentMethodDeadline} só aparecem quando o pedido
 * aguarda uma nova forma de pagamento.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CheckoutResponse(
        String orderId,
        OrderStatus status,
        String message,
        String paymentMethodUrl,
        Instant paymentMethodDeadline
) {

    public CheckoutResponse(String orderId, OrderStatus status, String message) {
        this(orderId, status, message, null, null);
    }
}
