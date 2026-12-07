package com.saga.camel.inventory.domain;

public enum ReleaseOutcome {
    /** A reserva foi desfeita e o estoque devolvido agora. */
    RELEASED,
    /** A reserva já tinha sido desfeita antes (retry da compensação). */
    ALREADY_RELEASED,
    /**
     * Não havia reserva (a reserva falhou ou ainda não chegou). Nada é devolvido,
     * e o pedido fica marcado como compensado para recusar uma reserva tardia.
     */
    NOTHING_TO_RELEASE
}
