package com.saga.camel.order.infrastructure;

import com.saga.camel.order.domain.Order;
import com.saga.camel.order.domain.OrderRepository;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/**
 * Devolve o estoque de pedidos cancelados fora da saga do Camel (prazo expirado ou
 * falha numa continuação). O pedido fica marcado até a devolução dar certo, então
 * uma falha aqui é refeita pelo job de expiração; o inventory é idempotente.
 */
@Component
class StockReleaser {

    private static final Logger log = LoggerFactory.getLogger(StockReleaser.class);

    private final ProducerTemplate producer;
    private final OrderRepository orders;

    StockReleaser(ProducerTemplate producer, OrderRepository orders) {
        this.producer = producer;
        this.orders = orders;
    }

    void release(Order order) {
        Exchange result = producer.request("direct:releaseInventory", exchange -> {
            exchange.getIn().setHeader("orderId", order.getOrderId());
            exchange.getIn().setHeader("productId", order.getProductId());
            exchange.getIn().setHeader("quantity", order.getQuantity());
        });
        if (result.getException() != null) {
            try (var ignored = MDC.putCloseable(OrderController.ORDER_ID_BAGGAGE, order.getOrderId())) {
                log.warn("Devolução do estoque do pedido {} falhou; será tentada de novo: {}",
                        order.getOrderId(), result.getException().getMessage());
            }
            return;
        }
        orders.markStockReleased(order.getOrderId());
    }
}
