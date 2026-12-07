package com.saga.camel.order.infrastructure;

import io.micrometer.tracing.BaggageInScope;
import io.micrometer.tracing.Tracer;
import org.apache.camel.Exchange;
import org.apache.camel.Route;
import org.apache.camel.support.RoutePolicySupport;

/**
 * As compensações rodam numa thread da saga do Camel, fora do contexto da
 * requisição original. Esta policy recoloca o orderId (header da saga) como
 * baggage enquanto a rota executa: ele volta ao MDC dos logs e segue nos
 * headers das chamadas HTTP feitas pela compensação.
 */
class OrderIdBaggageRoutePolicy extends RoutePolicySupport {

    private final Tracer tracer;

    OrderIdBaggageRoutePolicy(Tracer tracer) {
        this.tracer = tracer;
    }

    @Override
    public void onExchangeBegin(Route route, Exchange exchange) {
        String orderId = exchange.getIn().getHeader("orderId", String.class);
        if (orderId != null) {
            exchange.setProperty(scopeKey(route), tracer.createBaggageInScope(OrderController.ORDER_ID_BAGGAGE, orderId));
        }
    }

    @Override
    public void onExchangeDone(Route route, Exchange exchange) {
        BaggageInScope scope = exchange.getProperty(scopeKey(route), BaggageInScope.class);
        if (scope != null) {
            exchange.removeProperty(scopeKey(route));
            scope.close();
        }
    }

    private static String scopeKey(Route route) {
        return "orderIdBaggageScope." + route.getRouteId();
    }
}
