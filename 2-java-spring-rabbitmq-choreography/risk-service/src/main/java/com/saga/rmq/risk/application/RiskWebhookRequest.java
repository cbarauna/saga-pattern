package com.saga.rmq.risk.application;

public record RiskWebhookRequest(
        String orderId,
        boolean approved,
        String reason
) {
}
