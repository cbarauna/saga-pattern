package com.saga.camel.order.application;

/**
 * Nova forma de pagamento para um pedido em AWAITING_PAYMENT_METHOD.
 * Os campos simulate* repetem os do checkout para testar a nova tentativa; são opcionais.
 */
public record PaymentMethodRequest(
        String paymentMethod,
        Boolean simulatePaymentFailure,
        Boolean simulateRiskPending,
        Boolean simulateRiskRejection,
        Integer simulatePaymentTransientFailures
) {
}
