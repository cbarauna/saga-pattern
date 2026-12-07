package com.saga.camel.order.infrastructure;

import com.saga.camel.order.application.CheckoutRequest;
import com.saga.camel.order.application.PendingRiskStore;
import com.saga.camel.order.application.RiskAnalysisResponse;
import com.saga.camel.order.application.RiskRejectedException;
import com.saga.camel.order.domain.Order;
import com.saga.camel.order.domain.OrderRepository;
import io.micrometer.tracing.Tracer;
import org.apache.camel.Exchange;
import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.http.base.HttpOperationFailedException;
import org.apache.camel.model.OnExceptionDefinition;
import org.apache.camel.model.SagaPropagation;
import org.apache.camel.model.dataformat.JsonLibrary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;

@Component
public class CheckoutSagaRoute extends RouteBuilder {

    private static final Logger log = LoggerFactory.getLogger(CheckoutSagaRoute.class);

    private final OrderRepository orderRepository;
    private final PendingRiskStore pendingRiskStore;
    private final String inventoryServiceUrl;
    private final String paymentServiceUrl;
    private final String riskServiceUrl;
    private final String riskCallbackUrl;
    private final int maxAttempts;
    private final long initialDelayMs;
    private final OrderIdBaggageRoutePolicy compensationBaggage;

    public CheckoutSagaRoute(
            OrderRepository orderRepository,
            PendingRiskStore pendingRiskStore,
            @Value("${inventory.service.url}") String inventoryServiceUrl,
            @Value("${payment.service.url}") String paymentServiceUrl,
            @Value("${risk.service.url}") String riskServiceUrl,
            @Value("${risk.callback-url}") String riskCallbackUrl,
            @Value("${saga.retry.max-attempts:3}") int maxAttempts,
            @Value("${saga.retry.initial-delay-ms:200}") long initialDelayMs,
            Tracer tracer
    ) {
        this.orderRepository = orderRepository;
        this.pendingRiskStore = pendingRiskStore;
        this.inventoryServiceUrl = inventoryServiceUrl;
        this.paymentServiceUrl = paymentServiceUrl;
        this.riskServiceUrl = riskServiceUrl;
        this.riskCallbackUrl = riskCallbackUrl;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.initialDelayMs = initialDelayMs;
        this.compensationBaggage = new OrderIdBaggageRoutePolicy(tracer);
    }

    @Override
    public void configure() {
        // Falhas que chegam ao fim da saga são registradas pelo OrderController, uma vez,
        // sem o "Failed delivery" e o stack trace que o Camel logaria em cada rota.
        errorHandler(defaultErrorHandler().logExhausted(false));

        // Retry só para falhas temporárias das chamadas HTTP: rede/timeout (IOException)
        // e respostas 5xx. Respostas 4xx são decisões de negócio e não são repetidas.
        // A redelivery reenvia só a chamada que falhou; os serviços chamados são
        // idempotentes por orderId, então repetir não reserva nem cobra duas vezes.
        retryTransient(onException(IOException.class));
        retryTransient(onException(HttpOperationFailedException.class)
                .onWhen(exchange -> {
                    HttpOperationFailedException ex = exchange.getException(HttpOperationFailedException.class);
                    return ex != null && ex.getStatusCode() >= 500;
                }));

        from("direct:checkoutSaga")
                .routeId("checkout-saga-orchestrator")
                .saga()
                    .propagation(SagaPropagation.REQUIRES_NEW)
                    .option("orderId", simple("${body.orderId}"))
                    .option("productId", simple("${body.productId}"))
                    .option("quantity", simple("${body.quantity}"))
                    .compensation("direct:cancelOrder")
                .process(exchange -> {
                    CheckoutRequest req = exchange.getIn().getBody(CheckoutRequest.class);
                    Order order = new Order(req.orderId(), req.productId(), req.quantity(), req.amount());
                    orderRepository.save(order);
                    exchange.setProperty("checkoutRequest", req);
                })
                .log(LoggingLevel.INFO, "Saga iniciada para o pedido ${exchangeProperty.checkoutRequest.orderId}")
                .to("direct:reserveInventory")
                .to("direct:analyzeRisk")
                .choice()
                    .when(header("riskPending").isEqualTo(true))
                        .process(exchange -> {
                            CheckoutRequest req = exchange.getProperty("checkoutRequest", CheckoutRequest.class);
                            pendingRiskStore.save(req);
                            log.info("Pedido {} aguardando o webhook da análise de risco", req.orderId());
                            orderRepository.findById(req.orderId()).ifPresent(order -> {
                                order.awaitRisk();
                                orderRepository.save(order);
                            });
                        })
                    .otherwise()
                        .to("direct:chargePayment")
                        .to("direct:confirmOrder")
                .end();

        from("direct:reserveInventory")
                .routeId("saga-step-reserve-inventory")
                .saga()
                    .propagation(SagaPropagation.MANDATORY)
                    .option("orderId", simple("${exchangeProperty.checkoutRequest.orderId}"))
                    .option("productId", simple("${exchangeProperty.checkoutRequest.productId}"))
                    .option("quantity", simple("${exchangeProperty.checkoutRequest.quantity}"))
                    .compensation("direct:releaseInventory")
                .process(exchange -> {
                    CheckoutRequest req = exchange.getProperty("checkoutRequest", CheckoutRequest.class);
                    exchange.getIn().setBody(Map.of(
                            "orderId", req.orderId(),
                            "productId", req.productId(),
                            "quantity", req.quantity()
                    ));
                })
                .marshal().json(JsonLibrary.Jackson)
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .setHeader(Exchange.HTTP_METHOD, constant("POST"))
                .to(inventoryServiceUrl + "/inventory/reserve?bridgeEndpoint=true")
                .log(LoggingLevel.INFO, "Estoque reservado para o pedido ${exchangeProperty.checkoutRequest.orderId}");

        from("direct:analyzeRisk")
                .routeId("saga-step-analyze-risk")
                .process(exchange -> {
                    CheckoutRequest req = exchange.getProperty("checkoutRequest", CheckoutRequest.class);
                    exchange.getIn().setBody(Map.of(
                            "orderId", req.orderId(),
                            "amount", req.amount(),
                            "simulateRiskPending", req.simulateRiskPending(),
                            "simulateRiskRejection", req.simulateRiskRejection(),
                            "callbackUrl", riskCallbackUrl
                    ));
                })
                .marshal().json(JsonLibrary.Jackson)
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .setHeader(Exchange.HTTP_METHOD, constant("POST"))
                .to(riskServiceUrl + "/risk/analyze?bridgeEndpoint=true")
                .unmarshal().json(JsonLibrary.Jackson, RiskAnalysisResponse.class)
                .process(exchange -> {
                    RiskAnalysisResponse response = exchange.getIn().getBody(RiskAnalysisResponse.class);
                    if ("REJECTED".equals(response.status())) {
                        throw new RiskRejectedException(response.orderId(), response.reason());
                    }
                    exchange.getIn().setHeader("riskPending", "PENDING".equals(response.status()));
                    log.info("Análise de risco do pedido {} retornou {}", response.orderId(), response.status());
                });

        from("direct:chargePayment")
                .routeId("saga-step-charge-payment")
                .process(exchange -> {
                    CheckoutRequest req = exchange.getProperty("checkoutRequest", CheckoutRequest.class);
                    exchange.getIn().setBody(Map.of(
                            "orderId", req.orderId(),
                            "amount", req.amount(),
                            "simulatePaymentFailure", req.simulatePaymentFailure(),
                            "simulateTransientFailures",
                            Objects.requireNonNullElse(req.simulatePaymentTransientFailures(), 0)
                    ));
                })
                .marshal().json(JsonLibrary.Jackson)
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .setHeader(Exchange.HTTP_METHOD, constant("POST"))
                .to(paymentServiceUrl + "/payments/charge?bridgeEndpoint=true")
                .log(LoggingLevel.INFO, "Pagamento aprovado para o pedido ${exchangeProperty.checkoutRequest.orderId}");

        from("direct:releaseInventory")
                .routeId("saga-compensation-release-inventory")
                .routePolicy(compensationBaggage)
                .log(LoggingLevel.WARN, "Compensação: devolvendo o estoque do pedido ${header.orderId}")
                .process(exchange -> {
                    String orderId = exchange.getIn().getHeader("orderId", String.class);
                    String productId = exchange.getIn().getHeader("productId", String.class);
                    Integer quantity = exchange.getIn().getHeader("quantity", Integer.class);
                    exchange.getIn().setBody(Map.of(
                            "orderId", orderId,
                            "productId", productId,
                            "quantity", quantity
                    ));
                })
                .marshal().json(JsonLibrary.Jackson)
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .setHeader(Exchange.HTTP_METHOD, constant("POST"))
                .to(inventoryServiceUrl + "/inventory/release?bridgeEndpoint=true");

        from("direct:confirmOrder")
                .routeId("saga-completion-confirm-order")
                .process(exchange -> {
                    CheckoutRequest request = exchange.getProperty("checkoutRequest", CheckoutRequest.class);
                    String orderId = request != null
                            ? request.orderId()
                            : exchange.getIn().getHeader("orderId", String.class);
                    orderRepository.findById(orderId).ifPresent(order -> {
                        order.confirm();
                        orderRepository.save(order);
                    });
                    log.info("Pedido {} confirmado", orderId);
                });

        from("direct:resumeApprovedRisk")
                .routeId("saga-resume-after-risk-approval")
                .process(exchange -> prepareContinuation(exchange, exchange.getIn().getBody(CheckoutRequest.class)))
                .to("direct:chargePayment")
                .to("direct:confirmOrder");

        from("direct:compensatePendingRisk")
                .routeId("saga-compensate-after-risk-result")
                .process(exchange -> prepareContinuation(exchange, exchange.getIn().getBody(CheckoutRequest.class)))
                .to("direct:releaseInventory")
                .to("direct:cancelOrder");

        from("direct:cancelOrder")
                .routeId("saga-compensation-cancel-order")
                .routePolicy(compensationBaggage)
                .process(exchange -> {
                    String orderId = exchange.getIn().getHeader("orderId", String.class);
                    orderRepository.findById(orderId).ifPresent(order -> {
                        order.cancel();
                        orderRepository.save(order);
                    });
                    log.warn("Compensação: pedido {} cancelado", orderId);
                });
    }

    private void prepareContinuation(org.apache.camel.Exchange exchange, CheckoutRequest request) {
        exchange.setProperty("checkoutRequest", request);
        exchange.getIn().setHeader("orderId", request.orderId());
        exchange.getIn().setHeader("productId", request.productId());
        exchange.getIn().setHeader("quantity", request.quantity());
    }

    private void retryTransient(OnExceptionDefinition clause) {
        clause.maximumRedeliveries(maxAttempts - 1)
                .redeliveryDelay(initialDelayMs)
                .useExponentialBackOff()
                .backOffMultiplier(2)
                .logRetryAttempted(false)
                .logExhausted(false)
                .onRedelivery(exchange -> {
                    int attempt = exchange.getIn().getHeader(Exchange.REDELIVERY_COUNTER, 1, Integer.class);
                    Throwable cause = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Throwable.class);
                    log.warn("Falha temporária ({}); tentativa {} de {}",
                            cause == null ? "?" : cause.getMessage(),
                            attempt + 1, maxAttempts);
                });
    }
}
