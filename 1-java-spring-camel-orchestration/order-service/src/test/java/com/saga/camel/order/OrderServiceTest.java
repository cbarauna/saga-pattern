package com.saga.camel.order;

import com.saga.camel.order.domain.Order;
import com.saga.camel.order.domain.OrderStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OrderServiceTest {

    @Test
    void shouldTransitionOrderThroughItsStates() {
        Order order = new Order("ord-1", "PS5", 1, new BigDecimal("3500.00"), "ana@customers.example");
        assertEquals(OrderStatus.PENDING, order.getStatus());
        assertEquals(1, order.getPaymentAttempts());

        Instant deadline = Instant.parse("2026-01-01T00:15:00Z");
        order.awaitPaymentMethod(deadline);
        assertEquals(OrderStatus.AWAITING_PAYMENT_METHOD, order.getStatus());
        assertEquals(deadline, order.getPaymentMethodDeadline());

        order.confirm();
        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
        assertNull(order.getPaymentMethodDeadline());

        order.cancel();
        assertEquals(OrderStatus.CANCELLED, order.getStatus());
    }
}
