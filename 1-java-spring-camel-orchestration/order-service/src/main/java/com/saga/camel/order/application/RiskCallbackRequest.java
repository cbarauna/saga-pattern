package com.saga.camel.order.application;

public record RiskCallbackRequest(
        String orderId,
        boolean approved,
        String reason
) {
}
