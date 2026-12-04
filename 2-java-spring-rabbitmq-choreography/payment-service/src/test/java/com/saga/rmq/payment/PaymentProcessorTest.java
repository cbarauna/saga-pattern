package com.saga.rmq.payment;

import com.saga.rmq.payment.domain.PaymentProcessor;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PaymentProcessorTest {

    @Test
    void shouldApproveAndFailPaymentsCorrectly() {
        PaymentProcessor processor = new PaymentProcessor();

        var completed = processor.charge("ord-rmq-1", new BigDecimal("3500.00"), false);
        assertEquals("COMPLETED", completed.status());

        var failed = processor.charge("ord-rmq-2", new BigDecimal("3500.00"), true);
        assertEquals("FAILED", failed.status());
    }
}
