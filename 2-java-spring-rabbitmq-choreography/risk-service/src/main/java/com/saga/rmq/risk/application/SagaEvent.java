package com.saga.rmq.risk.application;

import java.math.BigDecimal;

public record SagaEvent(
        String orderId,
        String productId,
        int quantity,
        BigDecimal amount,
        boolean simulatePaymentFailure,
        boolean simulateRiskPending,
        boolean simulateRiskRejection,
        String reason
) {
    public SagaEvent withReason(String newReason) {
        return new SagaEvent(
                orderId, productId, quantity, amount, simulatePaymentFailure,
                simulateRiskPending, simulateRiskRejection, newReason
        );
    }
}
