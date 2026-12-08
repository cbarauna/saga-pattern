package com.saga.camel.order.domain;

/** Eventos de negócio do pedido, publicados para outros serviços (notificação). */
public enum OrderEventType {
    /** Checkout aceito: pedido recebido. */
    RECEIVED("order.received"),
    /** Pagamento aprovado e pedido confirmado: pedido processado. */
    CONFIRMED("order.confirmed"),
    /** O cliente precisa escolher outra forma de pagamento (o motivo nunca vai no evento). */
    PAYMENT_ACTION_REQUIRED("order.payment-action-required"),
    /** Pedido encerrado sem compra. */
    CANCELLED("order.cancelled");

    private final String routingKey;

    OrderEventType(String routingKey) {
        this.routingKey = routingKey;
    }

    public String routingKey() {
        return routingKey;
    }
}
