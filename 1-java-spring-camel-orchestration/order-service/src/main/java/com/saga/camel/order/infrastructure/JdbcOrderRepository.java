package com.saga.camel.order.infrastructure;

import com.saga.camel.order.domain.Order;
import com.saga.camel.order.domain.OrderEventType;
import com.saga.camel.order.domain.OrderRepository;
import com.saga.camel.order.domain.OrderStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
class JdbcOrderRepository implements OrderRepository {

    private static final String COLUMNS = """
            order_id, product_id, quantity, amount, customer_email, status, payment_attempts, payment_method,
            payment_method_deadline""";

    private final JdbcClient jdbc;
    private final OutboxWriter outbox;

    JdbcOrderRepository(JdbcClient jdbc, OutboxWriter outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    // Toda escrita que muda o pedido grava os eventos dele no outbox na mesma transação.

    @Override
    @Transactional
    public boolean insert(Order order) {
        boolean inserted = jdbc.sql("""
                        INSERT INTO orders (order_id, product_id, quantity, amount, customer_email, status,
                                            payment_attempts)
                        VALUES (:orderId, :productId, :quantity, :amount, :customerEmail, :status, :attempts)
                        ON CONFLICT (order_id) DO NOTHING
                        """)
                .param("orderId", order.getOrderId())
                .param("productId", order.getProductId())
                .param("quantity", order.getQuantity())
                .param("amount", order.getAmount())
                .param("customerEmail", order.getCustomerEmail())
                .param("status", order.getStatus().name())
                .param("attempts", order.getPaymentAttempts())
                .update() == 1;
        if (inserted) {
            outbox.append(order);
        }
        return inserted;
    }

    @Override
    @Transactional
    public void save(Order order) {
        jdbc.sql("""
                        UPDATE orders
                           SET status = :status, payment_attempts = :attempts, payment_method = :paymentMethod,
                               payment_method_deadline = :deadline, updated_at = now()
                         WHERE order_id = :orderId
                        """)
                .param("orderId", order.getOrderId())
                .param("status", order.getStatus().name())
                .param("attempts", order.getPaymentAttempts())
                .param("paymentMethod", order.getPaymentMethod())
                .param("deadline", timestamp(order.getPaymentMethodDeadline()))
                .update();
        outbox.append(order);
    }

    @Override
    public Optional<Order> findById(String orderId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM orders WHERE order_id = :orderId")
                .param("orderId", orderId)
                .query(JdbcOrderRepository::map)
                .optional();
    }

    @Override
    public boolean startNewPaymentAttempt(String orderId, int expectedAttempt, String paymentMethod, Instant now) {
        return jdbc.sql("""
                        UPDATE orders
                           SET status = 'PENDING', payment_attempts = payment_attempts + 1,
                               payment_method = :paymentMethod, payment_method_deadline = NULL, updated_at = now()
                         WHERE order_id = :orderId
                           AND status = 'AWAITING_PAYMENT_METHOD'
                           AND payment_attempts = :expectedAttempt
                           AND payment_method_deadline > :now
                        """)
                .param("orderId", orderId)
                .param("expectedAttempt", expectedAttempt)
                .param("paymentMethod", paymentMethod)
                .param("now", timestamp(now))
                .update() == 1;
    }

    @Override
    @Transactional
    public List<String> expireAwaitingPaymentMethod(Instant now) {
        List<Order> expired = jdbc.sql("""
                        UPDATE orders
                           SET status = 'CANCELLED', payment_method_deadline = NULL,
                               stock_release_pending = TRUE, updated_at = now()
                         WHERE status = 'AWAITING_PAYMENT_METHOD' AND payment_method_deadline <= :now
                        RETURNING
                        """ + COLUMNS)
                .param("now", timestamp(now))
                .query(JdbcOrderRepository::map)
                .list();
        expired.forEach(order -> outbox.append(order, OrderEventType.CANCELLED));
        return expired.stream().map(Order::getOrderId).toList();
    }

    @Override
    @Transactional
    public List<String> expireAwaitingRisk(Instant pendingSince) {
        // Um só comando: apagar o checkout pendente e cancelar o pedido acontecem juntos.
        // O webhook disputa a mesma linha de pending_risk_checkouts (DELETE ... RETURNING),
        // então só um dos dois fica com o pedido; o outro vê o estado final.
        List<Order> expired = jdbc.sql("""
                        WITH expired AS (
                            DELETE FROM pending_risk_checkouts p
                             USING orders o
                             WHERE p.order_id = o.order_id
                               AND o.status = 'AWAITING_RISK'
                               AND p.created_at <= :pendingSince
                            RETURNING p.order_id
                        )
                        UPDATE orders
                           SET status = 'CANCELLED', payment_method_deadline = NULL,
                               stock_release_pending = TRUE, updated_at = now()
                         WHERE order_id IN (SELECT order_id FROM expired)
                        RETURNING
                        """ + COLUMNS)
                .param("pendingSince", timestamp(pendingSince))
                .query(JdbcOrderRepository::map)
                .list();
        expired.forEach(order -> outbox.append(order, OrderEventType.CANCELLED));
        return expired.stream().map(Order::getOrderId).toList();
    }

    @Override
    @Transactional
    public void cancelWithPendingStockRelease(String orderId) {
        boolean wasCancelled = jdbc.sql("SELECT status FROM orders WHERE order_id = :orderId FOR UPDATE")
                .param("orderId", orderId)
                .query(String.class)
                .optional()
                .map(OrderStatus.CANCELLED.name()::equals)
                .orElse(true);
        jdbc.sql("""
                        UPDATE orders
                           SET status = 'CANCELLED', payment_method_deadline = NULL,
                               stock_release_pending = TRUE, updated_at = now()
                         WHERE order_id = :orderId
                        RETURNING
                        """ + COLUMNS)
                .param("orderId", orderId)
                .query(JdbcOrderRepository::map)
                .optional()
                .filter(order -> !wasCancelled)
                .ifPresent(order -> outbox.append(order, OrderEventType.CANCELLED));
    }

    @Override
    public List<Order> findPendingStockRelease() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM orders WHERE stock_release_pending ORDER BY updated_at LIMIT 100")
                .query(JdbcOrderRepository::map)
                .list();
    }

    @Override
    public void markStockReleased(String orderId) {
        jdbc.sql("UPDATE orders SET stock_release_pending = FALSE, updated_at = now() WHERE order_id = :orderId")
                .param("orderId", orderId)
                .update();
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Order map(ResultSet rs, int rowNum) throws SQLException {
        Timestamp deadline = rs.getTimestamp("payment_method_deadline");
        return Order.restore(
                rs.getString("order_id"),
                rs.getString("product_id"),
                rs.getInt("quantity"),
                rs.getBigDecimal("amount"),
                rs.getString("customer_email"),
                OrderStatus.valueOf(rs.getString("status")),
                rs.getInt("payment_attempts"),
                rs.getString("payment_method"),
                deadline == null ? null : deadline.toInstant()
        );
    }
}
