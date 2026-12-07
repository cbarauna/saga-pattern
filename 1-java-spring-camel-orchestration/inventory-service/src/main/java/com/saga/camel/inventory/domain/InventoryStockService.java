package com.saga.camel.inventory.domain;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * Reserva e devolução de estoque idempotentes por pedido.
 * Repetir reserve ou release com o mesmo orderId não altera o saldo de novo,
 * o que permite ao orquestrador fazer retry com segurança.
 */
@Service
public class InventoryStockService {

    private final InventoryRepository repository;

    public InventoryStockService(InventoryRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public ReserveOutcome reserve(String orderId, String productId, int quantity) {
        if (quantity <= 0) {
            return ReserveOutcome.INSUFFICIENT_STOCK;
        }
        if (!repository.insertReservationIfAbsent(orderId, productId, quantity, ReservationStatus.RESERVED)) {
            return repository.findReservation(orderId)
                    .map(existing -> existing.status() == ReservationStatus.RESERVED
                            ? ReserveOutcome.ALREADY_RESERVED
                            : ReserveOutcome.ALREADY_RELEASED)
                    // Sem reserva e sem inserção: o produto não existe.
                    .orElse(ReserveOutcome.INSUFFICIENT_STOCK);
        }
        if (!repository.decrementStock(productId, quantity)) {
            // Desfaz a reserva recém-criada: sem saldo, nada fica registrado.
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return ReserveOutcome.INSUFFICIENT_STOCK;
        }
        return ReserveOutcome.RESERVED;
    }

    @Transactional
    public ReleaseOutcome release(String orderId, String productId, int quantity) {
        var released = repository.markReleased(orderId);
        if (released.isPresent()) {
            // Devolve a quantidade reservada, não a informada na chamada.
            repository.incrementStock(released.get().productId(), released.get().quantity());
            return ReleaseOutcome.RELEASED;
        }
        if (repository.findReservation(orderId).isPresent()) {
            return ReleaseOutcome.ALREADY_RELEASED;
        }
        if (quantity > 0) {
            repository.insertReservationIfAbsent(orderId, productId, quantity, ReservationStatus.RELEASED);
        }
        return ReleaseOutcome.NOTHING_TO_RELEASE;
    }

    @Transactional(readOnly = true)
    public int getAvailableStock(String productId) {
        return repository.availableStock(productId);
    }
}
