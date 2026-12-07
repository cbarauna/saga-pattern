package com.saga.camel.inventory.infrastructure;

import com.saga.camel.inventory.domain.InventoryRepository;
import com.saga.camel.inventory.domain.Reservation;
import com.saga.camel.inventory.domain.ReservationStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

@Repository
class JdbcInventoryRepository implements InventoryRepository {

    private final JdbcClient jdbc;

    JdbcInventoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean insertReservationIfAbsent(String orderId, String productId, int quantity, ReservationStatus status) {
        // O SELECT em products evita erro de chave estrangeira para produto inexistente;
        // ON CONFLICT faz a segunda chamada com o mesmo pedido não inserir nada.
        return jdbc.sql("""
                        INSERT INTO reservations (order_id, product_id, quantity, status)
                        SELECT :orderId, product_id, :quantity, :status
                          FROM products
                         WHERE product_id = :productId
                        ON CONFLICT (order_id) DO NOTHING
                        """)
                .param("orderId", orderId)
                .param("productId", productId)
                .param("quantity", quantity)
                .param("status", status.name())
                .update() == 1;
    }

    @Override
    public Optional<Reservation> findReservation(String orderId) {
        return jdbc.sql("SELECT order_id, product_id, quantity, status FROM reservations WHERE order_id = :orderId")
                .param("orderId", orderId)
                .query(JdbcInventoryRepository::mapReservation)
                .optional();
    }

    @Override
    public boolean decrementStock(String productId, int quantity) {
        return jdbc.sql("""
                        UPDATE products
                           SET available_stock = available_stock - :quantity, updated_at = now()
                         WHERE product_id = :productId AND available_stock >= :quantity
                        """)
                .param("productId", productId)
                .param("quantity", quantity)
                .update() == 1;
    }

    @Override
    public void incrementStock(String productId, int quantity) {
        jdbc.sql("""
                        UPDATE products
                           SET available_stock = available_stock + :quantity, updated_at = now()
                         WHERE product_id = :productId
                        """)
                .param("productId", productId)
                .param("quantity", quantity)
                .update();
    }

    @Override
    public Optional<Reservation> markReleased(String orderId) {
        return jdbc.sql("""
                        UPDATE reservations
                           SET status = 'RELEASED', updated_at = now()
                         WHERE order_id = :orderId AND status = 'RESERVED'
                        RETURNING order_id, product_id, quantity, status
                        """)
                .param("orderId", orderId)
                .query(JdbcInventoryRepository::mapReservation)
                .optional();
    }

    @Override
    public int availableStock(String productId) {
        return jdbc.sql("SELECT available_stock FROM products WHERE product_id = :productId")
                .param("productId", productId)
                .query(Integer.class)
                .optional()
                .orElse(0);
    }

    private static Reservation mapReservation(ResultSet rs, int rowNum) throws SQLException {
        return new Reservation(
                rs.getString("order_id"),
                rs.getString("product_id"),
                rs.getInt("quantity"),
                ReservationStatus.valueOf(rs.getString("status"))
        );
    }
}
