package com.saga.camel.order.infrastructure;

import com.saga.camel.order.domain.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

/**
 * Cancela os pedidos que passaram do prazo, em AWAITING_PAYMENT_METHOD (o cliente não
 * enviou outra forma de pagamento) ou em AWAITING_RISK (o bureau não respondeu), e
 * devolve o estoque deles (e de qualquer cancelamento cuja devolução ainda esteja
 * pendente). As transições são condicionais no banco, então várias réplicas podem
 * rodar o job.
 */
@Component
class OrderExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(OrderExpiryJob.class);

    private final OrderRepository orders;
    private final StockReleaser stockReleaser;
    private final RiskDecisionSettings riskDecision;
    private final Clock clock;

    OrderExpiryJob(OrderRepository orders, StockReleaser stockReleaser, RiskDecisionSettings riskDecision,
                   Clock clock) {
        this.orders = orders;
        this.stockReleaser = stockReleaser;
        this.riskDecision = riskDecision;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${order.payment-method.expiry-check-interval:30s}",
            initialDelayString = "${order.payment-method.expiry-check-interval:30s}")
    void run() {
        Instant now = clock.instant();
        for (String orderId : orders.expireAwaitingPaymentMethod(now)) {
            logCancelled(orderId, "prazo para trocar a forma de pagamento expirou");
        }
        for (String orderId : orders.expireAwaitingRisk(now.minus(riskDecision.timeout()))) {
            logCancelled(orderId, "o bureau de risco não respondeu dentro do prazo");
        }
        orders.findPendingStockRelease().forEach(stockReleaser::release);
    }

    private static void logCancelled(String orderId, String reason) {
        // O job roda fora de qualquer requisição: o orderId entra no MDC à mão.
        try (var ignored = MDC.putCloseable(OrderController.ORDER_ID_BAGGAGE, orderId)) {
            log.warn("Pedido {} cancelado: {}", orderId, reason);
        }
    }
}
