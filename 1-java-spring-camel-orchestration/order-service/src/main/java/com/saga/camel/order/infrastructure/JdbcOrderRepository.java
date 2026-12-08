package com.saga.camel.order.infrastructure;

import com.saga.camel.order.domain.Order;
import com.saga.camel.order.domain.OrderRepository;
import com.saga.camel.order.domain.OrderStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
class JdbcOrderRepository implements OrderRepository {

    private static final String COLUMNS = """
            order_id, product_id, quantity, amount, status, payment_attempts, payment_method, payment_method_deadline""";

    private final JdbcClient jdbc;

    JdbcOrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean insert(Order order) {
        return jdbc.sql("""
                        INSERT INTO orders (order_id, product_id, quantity, amount, status, payment_attempts)
                        VALUES (:orderId, :productId, :quantity, :amount, :status, :attempts)
                        ON CONFLICT (order_id) DO NOTHING
                        """)
                .param("orderId", order.getOrderId())
                .param("productId", order.getProductId())
                .param("quantity", order.getQuantity())
                .param("amount", order.getAmount())
                .param("status", order.getStatus().name())
                .param("attempts", order.getPaymentAttempts())
                .update() == 1;
    }

    @Override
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
    public List<String> expireAwaitingPaymentMethod(Instant now) {
        return jdbc.sql("""
                        UPDATE orders
                           SET status = 'CANCELLED', payment_method_deadline = NULL,
                               stock_release_pending = TRUE, updated_at = now()
                         WHERE status = 'AWAITING_PAYMENT_METHOD' AND payment_method_deadline <= :now
                        RETURNING order_id
                        """)
                .param("now", timestamp(now))
                .query(String.class)
                .list();
    }

    @Override
    public void cancelWithPendingStockRelease(String orderId) {
        jdbc.sql("""
                        UPDATE orders
                           SET status = 'CANCELLED', payment_method_deadline = NULL,
                               stock_release_pending = TRUE, updated_at = now()
                         WHERE order_id = :orderId
                        """)
                .param("orderId", orderId)
                .update();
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
                OrderStatus.valueOf(rs.getString("status")),
                rs.getInt("payment_attempts"),
                rs.getString("payment_method"),
                deadline == null ? null : deadline.toInstant()
        );
    }
}
