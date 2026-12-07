package com.saga.camel.payment;

import com.saga.camel.payment.domain.PaymentProcessor;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentProcessorTest {

    private final PaymentProcessor processor = new PaymentProcessor();

    @Test
    void shouldApproveOrFailPaymentBasedOnSimulationFlag() {
        assertEquals("APPROVED", processor.charge("ord-1", new BigDecimal("3500.00"), false).record().status());
        assertEquals("FAILED", processor.charge("ord-2", new BigDecimal("3500.00"), true).record().status());
    }

    @Test
    void repeatedChargeReturnsTheFirstResultWithoutChargingAgain() {
        var first = processor.charge("ord-1", new BigDecimal("100.00"), false);
        var second = processor.charge("ord-1", new BigDecimal("999.00"), true);

        assertFalse(first.replayed());
        assertTrue(second.replayed());
        assertEquals(first.record(), second.record());
    }

    @Test
    void transientFailuresStopAfterTheConfiguredCount() {
        assertTrue(processor.shouldFailTransiently("ord-1", 2));
        assertTrue(processor.shouldFailTransiently("ord-1", 2));
        assertFalse(processor.shouldFailTransiently("ord-1", 2));
        assertFalse(processor.shouldFailTransiently("ord-2", 0));
    }
}
