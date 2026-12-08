package com.saga.camel.notification.infrastructure;

import com.saga.camel.notification.application.NotificationRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
class JdbcNotificationRepository implements NotificationRepository {

    private final JdbcClient jdbc;

    JdbcNotificationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean claim(String dedupeKey, String eventId, String orderId, String type, String recipient,
                         String subject, Status status) {
        return jdbc.sql("""
                        INSERT INTO notifications (dedupe_key, event_id, order_id, type, recipient, subject, status)
                        VALUES (:dedupeKey, :eventId, :orderId, :type, :recipient, :subject, :status)
                        ON CONFLICT (dedupe_key) DO NOTHING
                        """)
                .param("dedupeKey", dedupeKey)
                .param("eventId", UUID.fromString(eventId))
                .param("orderId", orderId)
                .param("type", type)
                .param("recipient", recipient)
                .param("subject", subject)
                .param("status", status.name())
                .update() == 1;
    }

    @Override
    public void markSent(String dedupeKey) {
        jdbc.sql("UPDATE notifications SET status = 'SENT', sent_at = now() WHERE dedupe_key = :dedupeKey")
                .param("dedupeKey", dedupeKey)
                .update();
    }

    @Override
    public void release(String dedupeKey) {
        jdbc.sql("DELETE FROM notifications WHERE dedupe_key = :dedupeKey AND status = 'SENDING'")
                .param("dedupeKey", dedupeKey)
                .update();
    }

    @Override
    public List<Notification> findByOrderId(String orderId) {
        return jdbc.sql("""
                        SELECT dedupe_key, order_id, type, recipient, subject, status
                          FROM notifications WHERE order_id = :orderId ORDER BY created_at
                        """)
                .param("orderId", orderId)
                .query((rs, n) -> new Notification(rs.getString("dedupe_key"), rs.getString("order_id"),
                        rs.getString("type"), rs.getString("recipient"), rs.getString("subject"),
                        Status.valueOf(rs.getString("status"))))
                .list();
    }
}
