package com.saga.camel.inventory.domain;

public enum ReserveOutcome {
    /** Estoque baixado agora. */
    RESERVED,
    /** O pedido já tinha reserva: nada muda (retry da mesma chamada). */
    ALREADY_RESERVED,
    /** Produto inexistente ou saldo menor que o pedido. */
    INSUFFICIENT_STOCK,
    /** O pedido já foi compensado; uma reserva tardia não é aceita. */
    ALREADY_RELEASED
}
