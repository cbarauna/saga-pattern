package com.saga.camel.risk.application;

public record RiskAnalysisResponse(
        String orderId,
        RiskStatus status,
        String reason
) {
}
