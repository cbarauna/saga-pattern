package com.saga.camel.payment.domain;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Cobrança idempotente por tentativa de pagamento ({@code paymentAttemptId}, ou o
 * orderId quando não informado): a primeira chamada decide o resultado e as seguintes
 * (retry do orquestrador) recebem o mesmo registro, sem cobrar de novo. Uma nova
 * forma de pagamento para o mesmo pedido chega com outra tentativa e é processada.
 */
@Service
public class PaymentProcessor {

    public record PaymentRecord(String orderId, String paymentAttemptId, BigDecimal amount, String status) {
    }

    /** {@code replayed} indica que o pedido já tinha sido cobrado antes. */
    public record ChargeResult(PaymentRecord record, boolean replayed) {
    }

    private final ConcurrentHashMap<String, PaymentRecord> payments = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> transientCalls = new ConcurrentHashMap<>();

    public ChargeResult charge(String orderId, String paymentAttemptId, BigDecimal amount, boolean simulateFailure) {
        String key = idempotencyKey(orderId, paymentAttemptId);
        boolean[] created = {false};
        PaymentRecord record = payments.computeIfAbsent(key, k -> {
            created[0] = true;
            return new PaymentRecord(orderId, key, amount, simulateFailure ? "FAILED" : "APPROVED");
        });
        return new ChargeResult(record, !created[0]);
    }

    /**
     * Simulação de indisponibilidade para testar o retry: as primeiras {@code failures}
     * chamadas do pedido devem falhar antes de qualquer cobrança.
     */
    public boolean shouldFailTransiently(String orderId, String paymentAttemptId, int failures) {
        if (failures <= 0) {
            return false;
        }
        return transientCalls.computeIfAbsent(idempotencyKey(orderId, paymentAttemptId), k -> new AtomicInteger())
                .incrementAndGet() <= failures;
    }

    public Optional<PaymentRecord> findByAttempt(String orderId, String paymentAttemptId) {
        return Optional.ofNullable(payments.get(idempotencyKey(orderId, paymentAttemptId)));
    }

    private static String idempotencyKey(String orderId, String paymentAttemptId) {
        return paymentAttemptId == null || paymentAttemptId.isBlank() ? orderId : paymentAttemptId;
    }
}
