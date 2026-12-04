package com.saga.camel.payment.domain;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PaymentProcessor {

    public record PaymentRecord(String orderId, BigDecimal amount, String status) {
    }

    private final ConcurrentHashMap<String, PaymentRecord> payments = new ConcurrentHashMap<>();

    public PaymentRecord charge(String orderId, BigDecimal amount, boolean simulateFailure) {
        if (simulateFailure) {
            PaymentRecord failed = new PaymentRecord(orderId, amount, "FAILED");
            payments.put(orderId, failed);
            return failed;
        }
        PaymentRecord approved = new PaymentRecord(orderId, amount, "APPROVED");
        payments.put(orderId, approved);
        return approved;
    }

    public Optional<PaymentRecord> findByOrderId(String orderId) {
        return Optional.ofNullable(payments.get(orderId));
    }
}
