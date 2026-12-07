package com.saga.camel.inventory.domain;

import java.util.Optional;

public interface InventoryRepository {

    /** Cria a reserva se o produto existe e o pedido ainda não tem uma; devolve se criou. */
    boolean insertReservationIfAbsent(String orderId, String productId, int quantity, ReservationStatus status);

    Optional<Reservation> findReservation(String orderId);

    /** Baixa o estoque só se houver saldo; devolve se baixou. */
    boolean decrementStock(String productId, int quantity);

    void incrementStock(String productId, int quantity);

    /** Marca como RELEASED uma reserva RESERVED; devolve a reserva se mudou. */
    Optional<Reservation> markReleased(String orderId);

    int availableStock(String productId);
}
