package com.saga.camel.order.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class Order {

    private final String orderId;
    private final String productId;
    private final int quantity;
    private final BigDecimal amount;
    private final String customerEmail;
    private OrderStatus status;
    private int paymentAttempts;
    private String paymentMethod;
    private Instant paymentMethodDeadline;
    /** Eventos gerados pelas transições, gravados no outbox junto com o pedido. */
    private final List<OrderEventType> pendingEvents = new ArrayList<>();

    public Order(String orderId, String productId, int quantity, BigDecimal amount, String customerEmail) {
        this(orderId, productId, quantity, amount, customerEmail, OrderStatus.PENDING, 1, null, null);
        pendingEvents.add(OrderEventType.RECEIVED);
    }

    private Order(String orderId, String productId, int quantity, BigDecimal amount, String customerEmail,
                  OrderStatus status, int paymentAttempts, String paymentMethod, Instant paymentMethodDeadline) {
        this.orderId = orderId;
        this.productId = productId;
        this.quantity = quantity;
        this.amount = amount;
        this.customerEmail = customerEmail;
        this.status = status;
        this.paymentAttempts = paymentAttempts;
        this.paymentMethod = paymentMethod;
        this.paymentMethodDeadline = paymentMethodDeadline;
    }

    /** Reconstrói um pedido lido do banco. */
    public static Order restore(String orderId, String productId, int quantity, BigDecimal amount,
                                String customerEmail, OrderStatus status, int paymentAttempts, String paymentMethod,
                                Instant paymentMethodDeadline) {
        return new Order(orderId, productId, quantity, amount, customerEmail, status, paymentAttempts, paymentMethod,
                paymentMethodDeadline);
    }

    public void confirm() {
        if (status != OrderStatus.CONFIRMED) {
            pendingEvents.add(OrderEventType.CONFIRMED);
        }
        this.status = OrderStatus.CONFIRMED;
        this.paymentMethodDeadline = null;
    }

    public void awaitRisk() {
        this.status = OrderStatus.AWAITING_RISK;
    }

    public void awaitPaymentMethod(Instant deadline) {
        this.status = OrderStatus.AWAITING_PAYMENT_METHOD;
        this.paymentMethodDeadline = deadline;
        pendingEvents.add(OrderEventType.PAYMENT_ACTION_REQUIRED);
    }

    public void cancel() {
        if (status != OrderStatus.CANCELLED) {
            pendingEvents.add(OrderEventType.CANCELLED);
        }
        this.status = OrderStatus.CANCELLED;
        this.paymentMethodDeadline = null;
    }

    /** Devolve e limpa os eventos ainda não gravados. */
    public List<OrderEventType> pullEvents() {
        List<OrderEventType> events = List.copyOf(pendingEvents);
        pendingEvents.clear();
        return events;
    }

    public String getOrderId() {
        return orderId;
    }

    public String getProductId() {
        return productId;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public int getPaymentAttempts() {
        return paymentAttempts;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public Instant getPaymentMethodDeadline() {
        return paymentMethodDeadline;
    }
}
