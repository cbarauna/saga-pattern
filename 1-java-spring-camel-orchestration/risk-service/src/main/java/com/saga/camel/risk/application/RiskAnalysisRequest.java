package com.saga.camel.risk.application;

import java.math.BigDecimal;

public record RiskAnalysisRequest(
        String orderId,
        BigDecimal amount,
        boolean simulateRiskPending,
        boolean simulateRiskRejection,
        String callbackUrl
) {
}
