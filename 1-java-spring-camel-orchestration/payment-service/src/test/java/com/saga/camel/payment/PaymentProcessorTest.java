package com.saga.camel.payment;

import com.saga.camel.payment.domain.PaymentProcessor;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class PaymentProcessorTest {

    @Test
    void shouldApproveOrFailPaymentBasedOnSimulationFlag() {
        PaymentProcessor processor = new PaymentProcessor();

        var approved = processor.charge("ord-1", new BigDecimal("3500.00"), false);
        assertEquals("APPROVED", approved.status());

        var failed = processor.charge("ord-2", new BigDecimal("3500.00"), true);
        assertEquals("FAILED", failed.status());
    }
}
