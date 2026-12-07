package com.saga.camel.order.application;

/** Recusa da análise de risco: falha de negócio, nunca repetida e nunca revelada ao cliente. */
public class RiskRejectedException extends RuntimeException {

    public RiskRejectedException(String orderId, String reason) {
        super("Risk analysis rejected order " + orderId + ": " + reason);
    }
}
