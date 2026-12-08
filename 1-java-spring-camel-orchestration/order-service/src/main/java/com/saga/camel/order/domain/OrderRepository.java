package com.saga.camel.order.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrderRepository {

    /** Grava um pedido novo; devolve false se o orderId já existe. */
    boolean insert(Order order);

    /** Atualiza status, tentativa e prazo de um pedido existente. */
    void save(Order order);

    Optional<Order> findById(String orderId);

    /**
     * Abre uma nova tentativa de pagamento, só se o pedido ainda aguarda uma forma
     * de pagamento, está na tentativa esperada e dentro do prazo. Condicional para
     * não disputar com a expiração nem aceitar o mesmo link duas vezes.
     */
    boolean startNewPaymentAttempt(String orderId, int expectedAttempt, String paymentMethod, Instant now);

    /** Cancela os pedidos cujo prazo passou e os marca para devolver o estoque; devolve os ids. */
    List<String> expireAwaitingPaymentMethod(Instant now);

    /**
     * Cancela os pedidos em AWAITING_RISK cuja análise ficou pendente desde antes de
     * {@code pendingSince}, descarta o checkout pendente (um webhook atrasado não retoma
     * mais a saga) e os marca para devolver o estoque; devolve os ids.
     */
    List<String> expireAwaitingRisk(Instant pendingSince);

    /**
     * Cancela o pedido fora da saga do Camel (continuação após o webhook de risco ou
     * uma nova forma de pagamento) e o marca para devolver o estoque.
     */
    void cancelWithPendingStockRelease(String orderId);

    List<Order> findPendingStockRelease();

    void markStockReleased(String orderId);
}
