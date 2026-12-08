package com.saga.camel.notification.domain;

import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

/**
 * Textos dos e-mails ao cliente. A troca de forma de pagamento tem um texto só,
 * usado tanto para pagamento recusado quanto para análise de risco negada: o
 * evento não traz o motivo e o e-mail nunca o menciona.
 */
public class NotificationComposer {

    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter DEADLINE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm", PT_BR);

    private final ZoneId zone;

    public NotificationComposer(ZoneId zone) {
        this.zone = zone;
    }

    /** Vazio para tipos de evento que não geram e-mail. */
    public Optional<EmailMessage> compose(OrderEvent event) {
        String items = event.quantity() + "x " + event.productId() + ", total " + money(event);
        return Optional.ofNullable(switch (event.type()) {
            case "order.received" -> new EmailMessage(event.customerEmail(),
                    "Recebemos seu pedido " + event.orderId(),
                    """
                    Olá!

                    Recebemos o seu pedido %s (%s).
                    Avisaremos assim que o pagamento for processado.
                    """.formatted(event.orderId(), items));
            case "order.confirmed" -> new EmailMessage(event.customerEmail(),
                    "Pedido " + event.orderId() + " confirmado",
                    """
                    Olá!

                    O pagamento foi aprovado e o seu pedido %s foi processado com sucesso (%s).
                    Obrigado pela compra!
                    """.formatted(event.orderId(), items));
            case "order.payment-action-required" -> new EmailMessage(event.customerEmail(),
                    "Pedido " + event.orderId() + ": escolha outra forma de pagamento",
                    """
                    Olá!

                    Não conseguimos concluir o pagamento do seu pedido %s (%s).
                    Para não perder a compra, escolha outra forma de pagamento até %s:

                    %s

                    Os itens do pedido ficam reservados para você até lá.
                    """.formatted(event.orderId(), items,
                            DEADLINE.format(event.paymentMethodDeadline().atZone(zone)), event.paymentMethodUrl()));
            case "order.cancelled" -> new EmailMessage(event.customerEmail(),
                    "Pedido " + event.orderId() + " cancelado",
                    """
                    Olá!

                    O seu pedido %s (%s) foi cancelado e a reserva dos itens foi desfeita.
                    Você pode fazer um novo pedido quando quiser.
                    """.formatted(event.orderId(), items));
            default -> null;
        });
    }

    private static String money(OrderEvent event) {
        return event.amount() == null ? "-" : NumberFormat.getCurrencyInstance(PT_BR).format(event.amount());
    }
}
