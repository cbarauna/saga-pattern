package com.saga.camel.notification.application;

import com.saga.camel.notification.application.NotificationRepository.Status;
import com.saga.camel.notification.domain.EmailMessage;
import com.saga.camel.notification.domain.NotificationComposer;
import com.saga.camel.notification.domain.OrderEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Um e-mail por evento, no máximo. O registro com a dedupeKey é feito antes do
 * envio: um evento repetido (o order-service publica pelo menos uma vez) encontra
 * o registro e é ignorado. Se o envio falhar, o registro é desfeito e a exceção
 * sobe para o retry do listener.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationComposer composer;
    private final NotificationRepository repository;
    private final EmailSender emailSender;

    public NotificationService(NotificationComposer composer, NotificationRepository repository,
                               EmailSender emailSender) {
        this.composer = composer;
        this.repository = repository;
        this.emailSender = emailSender;
    }

    public void handle(OrderEvent event) {
        Optional<EmailMessage> composed = composer.compose(event);
        if (composed.isEmpty()) {
            log.info("Evento {} do pedido {} não gera notificação", event.type(), event.orderId());
            return;
        }
        EmailMessage email = composed.get();
        if (email.to() == null || email.to().isBlank()) {
            if (claim(event, email, Status.SKIPPED)) {
                log.warn("Pedido {} sem e-mail do cliente; notificação {} não enviada", event.orderId(), event.type());
            }
            return;
        }
        if (!claim(event, email, Status.SENDING)) {
            log.info("Notificação {} do pedido {} já enviada; evento repetido ignorado", event.type(), event.orderId());
            return;
        }
        try {
            emailSender.send(email);
        } catch (RuntimeException ex) {
            repository.release(event.dedupeKey());
            log.warn("Falha ao enviar a notificação {} do pedido {}: {}", event.type(), event.orderId(), ex.getMessage());
            throw ex;
        }
        repository.markSent(event.dedupeKey());
        log.info("Notificação {} enviada para o pedido {}", event.type(), event.orderId());
    }

    private boolean claim(OrderEvent event, EmailMessage email, Status status) {
        return repository.claim(event.dedupeKey(), event.eventId(), event.orderId(), event.type(), email.to(),
                email.subject(), status);
    }
}
