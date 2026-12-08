package com.saga.camel.order.application;

import java.util.Optional;

/** Checkouts aguardando o webhook do bureau de risco. */
public interface PendingRiskStore {

    void save(CheckoutRequest request);

    /** Remove e devolve o checkout pendente; só uma chamada concorrente o recebe. */
    Optional<CheckoutRequest> remove(String orderId);
}
