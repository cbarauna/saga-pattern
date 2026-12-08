package com.saga.camel.notification.application;

import java.util.List;

public interface NotificationRepository {

    enum Status { SENDING, SENT, SKIPPED }

    record Notification(String dedupeKey, String orderId, String type, String recipient, String subject,
                        Status status) {
    }

    /** Registra a notificação se a chave ainda não existe; devolve se registrou. */
    boolean claim(String dedupeKey, String eventId, String orderId, String type, String recipient, String subject,
                  Status status);

    void markSent(String dedupeKey);

    /** Desfaz o registro de um envio que falhou, para o retry poder tentar de novo. */
    void release(String dedupeKey);

    List<Notification> findByOrderId(String orderId);
}
