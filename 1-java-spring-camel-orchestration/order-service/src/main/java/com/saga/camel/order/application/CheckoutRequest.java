package com.saga.camel.order.application;

import java.math.BigDecimal;

public record CheckoutRequest(
        String orderId,
        String productId,
        int quantity,
        BigDecimal amount,
        boolean simulatePaymentFailure,
        boolean simulateRiskPending,
        boolean simulateRiskRejection
) {
}
