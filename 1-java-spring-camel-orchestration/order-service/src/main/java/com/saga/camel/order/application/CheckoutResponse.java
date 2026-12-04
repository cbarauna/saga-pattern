package com.saga.camel.order.application;

import com.saga.camel.order.domain.OrderStatus;

public record CheckoutResponse(
        String orderId,
        OrderStatus status,
        String message
) {
}
