package com.saga.camel.payment.domain;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Cobrança idempotente por pedido: a primeira chamada decide o resultado e as
 * seguintes (retry do orquestrador) recebem o mesmo registro, sem cobrar de novo.
 */
@Service
public class PaymentProcessor {

    public record PaymentRecord(String orderId, BigDecimal amount, String status) {
    }

    /** {@code replayed} indica que o pedido já tinha sido cobrado antes. */
    public record ChargeResult(PaymentRecord record, boolean replayed) {
    }

    private final ConcurrentHashMap<String, PaymentRecord> payments = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> transientCalls = new ConcurrentHashMap<>();

    public ChargeResult charge(String orderId, BigDecimal amount, boolean simulateFailure) {
        boolean[] created = {false};
        PaymentRecord record = payments.computeIfAbsent(orderId, id -> {
            created[0] = true;
            return new PaymentRecord(id, amount, simulateFailure ? "FAILED" : "APPROVED");
        });
        return new ChargeResult(record, !created[0]);
    }

    /**
     * Simulação de indisponibilidade para testar o retry: as primeiras {@code failures}
     * chamadas do pedido devem falhar antes de qualquer cobrança.
     */
    public boolean shouldFailTransiently(String orderId, int failures) {
        if (failures <= 0) {
            return false;
        }
        return transientCalls.computeIfAbsent(orderId, id -> new AtomicInteger()).incrementAndGet() <= failures;
    }

    public Optional<PaymentRecord> findByOrderId(String orderId) {
        return Optional.ofNullable(payments.get(orderId));
    }
}
