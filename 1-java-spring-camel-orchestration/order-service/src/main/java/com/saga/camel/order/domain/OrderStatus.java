package com.saga.camel.order.domain;

public enum OrderStatus {
    PENDING,
    AWAITING_RISK,
    /** Pagamento recusado ou risco negado: o estoque segue reservado até o prazo para trocar a forma de pagamento. */
    AWAITING_PAYMENT_METHOD,
    CONFIRMED,
    CANCELLED
}
