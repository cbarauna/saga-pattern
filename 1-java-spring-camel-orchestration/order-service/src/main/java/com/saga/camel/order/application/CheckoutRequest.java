package com.saga.camel.order.application;

import java.math.BigDecimal;

public record CheckoutRequest(
        String orderId,
        String productId,
        int quantity,
        BigDecimal amount,
        boolean simulatePaymentFailure,
        boolean simulateRiskPending,
        boolean simulateRiskRejection,
        // Opcional: quantas chamadas ao payment respondem 503 antes de processar (teste do retry).
        Integer simulatePaymentTransientFailures,
        // Destinatário das notificações do pedido (opcional; sem ele nenhum e-mail é enviado).
        String customerEmail
) {
}
