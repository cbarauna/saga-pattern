package com.saga.camel.order;

import com.saga.camel.order.domain.Order;
import com.saga.camel.order.domain.OrderStatus;
import com.saga.camel.order.infrastructure.InMemoryOrderRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class OrderServiceTest {

    @Test
    void shouldTransitionOrderFromPendingToConfirmedAndCancelled() {
        InMemoryOrderRepository repository = new InMemoryOrderRepository();
        Order order = new Order("ord-1", "PS5", 1, new BigDecimal("3500.00"));
        repository.save(order);

        assertEquals(OrderStatus.PENDING, repository.findById("ord-1").orElseThrow().getStatus());

        order.confirm();
        repository.save(order);
        assertEquals(OrderStatus.CONFIRMED, repository.findById("ord-1").orElseThrow().getStatus());

        order.cancel();
        repository.save(order);
        assertEquals(OrderStatus.CANCELLED, repository.findById("ord-1").orElseThrow().getStatus());
    }
}
