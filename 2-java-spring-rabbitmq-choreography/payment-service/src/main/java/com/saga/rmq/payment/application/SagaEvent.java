package com.saga.rmq.payment.application;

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
}
