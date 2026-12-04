package com.saga.camel.risk.application;

public record RiskWebhookRequest(
        String orderId,
        boolean approved,
        String reason
) {
}
