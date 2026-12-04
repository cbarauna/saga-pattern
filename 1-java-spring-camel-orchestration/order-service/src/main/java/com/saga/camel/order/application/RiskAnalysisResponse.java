package com.saga.camel.order.application;

public record RiskAnalysisResponse(
        String orderId,
        String status,
        String reason
) {
}
