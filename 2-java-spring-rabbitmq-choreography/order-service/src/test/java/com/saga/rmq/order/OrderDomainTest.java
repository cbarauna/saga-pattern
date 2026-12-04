package com.saga.rmq.order;

import com.saga.rmq.order.domain.Order;
import com.saga.rmq.order.domain.OrderStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderDomainTest {

    @Test
    void shouldUpdateOrderStatusCorrectly() {
        Order order = new Order("ord-rmq-1", "PS5", 1, new BigDecimal("3500.00"));
        assertEquals(OrderStatus.PENDING, order.getStatus());

        order.confirm();
        assertEquals(OrderStatus.CONFIRMED, order.getStatus());

        order.cancel();
        assertEquals(OrderStatus.CANCELLED, order.getStatus());
    }
}
