package com.saga.camel.order.infrastructure;

import com.saga.camel.order.domain.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * Cancela os pedidos que passaram do prazo em AWAITING_PAYMENT_METHOD e devolve o
 * estoque deles (e de qualquer cancelamento cuja devolução ainda esteja pendente).
 * As transições são condicionais no banco, então várias réplicas podem rodar o job.
 */
@Component
class PaymentMethodExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentMethodExpiryJob.class);

    private final OrderRepository orders;
    private final StockReleaser stockReleaser;
    private final Clock clock;

    PaymentMethodExpiryJob(OrderRepository orders, StockReleaser stockReleaser, Clock clock) {
        this.orders = orders;
        this.stockReleaser = stockReleaser;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${order.payment-method.expiry-check-interval:30s}",
            initialDelayString = "${order.payment-method.expiry-check-interval:30s}")
    void run() {
        for (String orderId : orders.expireAwaitingPaymentMethod(clock.instant())) {
            // O job roda fora de qualquer requisição: o orderId entra no MDC à mão.
            try (var ignored = MDC.putCloseable(OrderController.ORDER_ID_BAGGAGE, orderId)) {
                log.warn("Pedido {} cancelado: prazo para trocar a forma de pagamento expirou", orderId);
            }
        }
        orders.findPendingStockRelease().forEach(stockReleaser::release);
    }
}
