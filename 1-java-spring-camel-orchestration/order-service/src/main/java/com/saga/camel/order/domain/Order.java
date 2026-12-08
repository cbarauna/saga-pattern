package com.saga.camel.order.domain;

import java.math.BigDecimal;
import java.time.Instant;

public class Order {

    private final String orderId;
    private final String productId;
    private final int quantity;
    private final BigDecimal amount;
    private OrderStatus status;
    private int paymentAttempts;
    private String paymentMethod;
    private Instant paymentMethodDeadline;

    public Order(String orderId, String productId, int quantity, BigDecimal amount) {
        this(orderId, productId, quantity, amount, OrderStatus.PENDING, 1, null, null);
    }

    private Order(String orderId, String productId, int quantity, BigDecimal amount, OrderStatus status,
                  int paymentAttempts, String paymentMethod, Instant paymentMethodDeadline) {
        this.orderId = orderId;
        this.productId = productId;
        this.quantity = quantity;
        this.amount = amount;
        this.status = status;
        this.paymentAttempts = paymentAttempts;
        this.paymentMethod = paymentMethod;
        this.paymentMethodDeadline = paymentMethodDeadline;
    }

    /** Reconstrói um pedido lido do banco. */
    public static Order restore(String orderId, String productId, int quantity, BigDecimal amount, OrderStatus status,
                                int paymentAttempts, String paymentMethod, Instant paymentMethodDeadline) {
        return new Order(orderId, productId, quantity, amount, status, paymentAttempts, paymentMethod,
                paymentMethodDeadline);
    }

    public void confirm() {
        this.status = OrderStatus.CONFIRMED;
        this.paymentMethodDeadline = null;
    }

    public void awaitRisk() {
        this.status = OrderStatus.AWAITING_RISK;
    }

    public void awaitPaymentMethod(Instant deadline) {
        this.status = OrderStatus.AWAITING_PAYMENT_METHOD;
        this.paymentMethodDeadline = deadline;
    }

    public void cancel() {
        this.status = OrderStatus.CANCELLED;
        this.paymentMethodDeadline = null;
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
