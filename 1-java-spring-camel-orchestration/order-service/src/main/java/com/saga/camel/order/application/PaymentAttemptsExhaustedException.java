package com.saga.camel.order.application;

/** O pedido falhou no pagamento em todas as tentativas permitidas e será cancelado. */
public class PaymentAttemptsExhaustedException extends RuntimeException {

    public PaymentAttemptsExhaustedException(String orderId, int attempts) {
        super("Order " + orderId + " failed payment in all " + attempts + " attempts");
    }
}
