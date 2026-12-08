package com.saga.camel.order.infrastructure;

import com.saga.camel.order.application.CheckoutRequest;
import com.saga.camel.order.application.PaymentAttemptsExhaustedException;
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
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Saga do checkout.
 *
 * <p>A saga do Camel cobre a reserva de estoque: se algo falhar de vez (estoque
 * insuficiente, serviço indisponível após os retries, tentativas de pagamento
 * esgotadas), o Camel compensa devolvendo o estoque e cancelando o pedido.
 *
 * <p>Pagamento recusado e risco negado não compensam: o pedido vai para
 * AWAITING_PAYMENT_METHOD com o estoque ainda reservado e a saga do Camel termina.
 * A continuação (webhook de risco ou nova forma de pagamento) roda pelas rotas
 * {@code direct:resume*}/{@code direct:retryWithNewPaymentMethod}; se ela falhar de vez,
 * o OrderController cancela o pedido e devolve o estoque pelo {@link StockReleaser}.
 */
@Component
public class CheckoutSagaRoute extends RouteBuilder {

    private static final Logger log = LoggerFactory.getLogger(CheckoutSagaRoute.class);
    private static final String CHECKOUT_REQUEST = "checkoutRequest";
    private static final String PAYMENT_ATTEMPT = "paymentAttempt";

    private final OrderRepository orderRepository;
    private final PendingRiskStore pendingRiskStore;
    private final PaymentMethodSettings paymentMethodSettings;
    private final Clock clock;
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
            PaymentMethodSettings paymentMethodSettings,
            Clock clock,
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
        this.paymentMethodSettings = paymentMethodSettings;
        this.clock = clock;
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
        // idempotentes (orderId ou tentativa de pagamento), então repetir não duplica nada.
        retryTransient(onException(IOException.class));
        retryTransient(onException(HttpOperationFailedException.class)
                .onWhen(exchange -> {
                    HttpOperationFailedException ex = exchange.getException(HttpOperationFailedException.class);
                    return ex != null && ex.getStatusCode() >= 500;
                }));

        // --- Checkout: saga do Camel em volta da reserva de estoque -----------------

        from("direct:checkoutSaga")
                .routeId("checkout-saga-orchestrator")
                .saga()
                    .propagation(SagaPropagation.REQUIRES_NEW)
                    .option("orderId", simple("${body.orderId}"))
                    .option("productId", simple("${body.productId}"))
                    .option("quantity", simple("${body.quantity}"))
                    .compensation("direct:cancelOrder")
                .process(exchange -> {
                    exchange.setProperty(CHECKOUT_REQUEST, exchange.getIn().getBody(CheckoutRequest.class));
                    exchange.setProperty(PAYMENT_ATTEMPT, 1);
                })
                .log(LoggingLevel.INFO, "Saga iniciada para o pedido ${exchangeProperty.checkoutRequest.orderId}")
                .to("direct:reserveInventory")
                .to("direct:paymentPhase");

        from("direct:reserveInventory")
                .routeId("saga-step-reserve-inventory")
                .saga()
                    .propagation(SagaPropagation.MANDATORY)
                    .option("orderId", simple("${exchangeProperty.checkoutRequest.orderId}"))
                    .option("productId", simple("${exchangeProperty.checkoutRequest.productId}"))
                    .option("quantity", simple("${exchangeProperty.checkoutRequest.quantity}"))
                    .compensation("direct:releaseInventory")
                .process(exchange -> {
                    CheckoutRequest req = checkoutRequest(exchange);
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

        // --- Fase de pagamento: risco + cobrança, usada no checkout e nas continuações ---

        from("direct:paymentPhase")
                .routeId("saga-payment-phase")
                .doTry()
                    .to("direct:analyzeRisk")
                    .choice()
                        .when(header("riskPending").isEqualTo(true))
                            .process(exchange -> {
                                CheckoutRequest req = checkoutRequest(exchange);
                                pendingRiskStore.save(req);
                                updateOrder(req.orderId(), Order::awaitRisk);
                                log.info("Pedido {} aguardando o webhook da análise de risco", req.orderId());
                            })
                        .otherwise()
                            .to("direct:chargeAndConfirm")
                    .end()
                    .endDoTry()
                .doCatch(RiskRejectedException.class)
                    .process(exchange -> awaitPaymentMethod(exchange, "análise de risco recusada"))
                .end();

        from("direct:chargeAndConfirm")
                .routeId("saga-charge-and-confirm")
                .doTry()
                    .to("direct:chargePayment")
                    .to("direct:confirmOrder")
                .doCatch(HttpOperationFailedException.class)
                    .onWhen(exchange -> isPaymentDeclined(exchange))
                    .process(exchange -> awaitPaymentMethod(exchange, "pagamento recusado"))
                .end();

        from("direct:analyzeRisk")
                .routeId("saga-step-analyze-risk")
                .process(exchange -> {
                    CheckoutRequest req = checkoutRequest(exchange);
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
                    CheckoutRequest req = checkoutRequest(exchange);
                    int attempt = exchange.getProperty(PAYMENT_ATTEMPT, 1, Integer.class);
                    exchange.getIn().setBody(Map.of(
                            "orderId", req.orderId(),
                            // Chave de idempotência da cobrança: o retry repete a mesma tentativa,
                            // uma nova forma de pagamento abre outra.
                            "paymentAttemptId", req.orderId() + "-" + attempt,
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

        from("direct:confirmOrder")
                .routeId("saga-completion-confirm-order")
                .process(exchange -> {
                    String orderId = checkoutRequest(exchange).orderId();
                    updateOrder(orderId, Order::confirm);
                    log.info("Pedido {} confirmado", orderId);
                });

        // --- Continuações, fora da saga do Camel ----------------------------------------

        from("direct:resumeApprovedRisk")
                .routeId("saga-resume-after-risk-approval")
                .process(this::prepareContinuation)
                .to("direct:chargeAndConfirm");

        from("direct:resumeRejectedRisk")
                .routeId("saga-resume-after-risk-rejection")
                .process(this::prepareContinuation)
                .process(exchange -> awaitPaymentMethod(exchange, "análise de risco recusada"));

        from("direct:retryWithNewPaymentMethod")
                .routeId("saga-retry-with-new-payment-method")
                .process(this::prepareContinuation)
                .log(LoggingLevel.INFO, "Nova tentativa de pagamento ${exchangeProperty.paymentAttempt} "
                        + "para o pedido ${exchangeProperty.checkoutRequest.orderId}")
                .to("direct:paymentPhase");

        // --- Compensações ---------------------------------------------------------------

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

        from("direct:cancelOrder")
                .routeId("saga-compensation-cancel-order")
                .routePolicy(compensationBaggage)
                .process(exchange -> {
                    String orderId = exchange.getIn().getHeader("orderId", String.class);
                    updateOrder(orderId, Order::cancel);
                    log.warn("Compensação: pedido {} cancelado", orderId);
                });
    }

    /**
     * Pagamento recusado ou risco negado: mantém o estoque reservado e espera outra
     * forma de pagamento até o prazo. Sem tentativas restantes, falha para o pedido ser
     * cancelado (pela saga no checkout, pelo controller nas continuações).
     */
    private void awaitPaymentMethod(Exchange exchange, String reason) {
        String orderId = checkoutRequest(exchange).orderId();
        Order order = orderRepository.findById(orderId).orElseThrow();
        int max = paymentMethodSettings.maxAttempts();
        if (order.getPaymentAttempts() >= max) {
            log.warn("Pedido {} sem tentativas de pagamento restantes ({} de {}): {}",
                    orderId, order.getPaymentAttempts(), max, reason);
            throw new PaymentAttemptsExhaustedException(orderId, order.getPaymentAttempts());
        }
        order.awaitPaymentMethod(clock.instant().plus(paymentMethodSettings.timeout()));
        orderRepository.save(order);
        log.warn("Pedido {} aguardando nova forma de pagamento (tentativa {} de {}): {}",
                orderId, order.getPaymentAttempts(), max, reason);
    }

    private static boolean isPaymentDeclined(Exchange exchange) {
        HttpOperationFailedException ex = exchange.getException(HttpOperationFailedException.class);
        if (ex == null) {
            ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, HttpOperationFailedException.class);
        }
        return ex != null && ex.getStatusCode() == 422 && ex.getUri() != null && ex.getUri().contains("/payments/");
    }

    private void updateOrder(String orderId, Consumer<Order> change) {
        orderRepository.findById(orderId).ifPresent(order -> {
            change.accept(order);
            orderRepository.save(order);
        });
    }

    private static CheckoutRequest checkoutRequest(Exchange exchange) {
        return exchange.getProperty(CHECKOUT_REQUEST, CheckoutRequest.class);
    }

    private void prepareContinuation(Exchange exchange) {
        CheckoutRequest request = exchange.getIn().getBody(CheckoutRequest.class);
        Order order = orderRepository.findById(request.orderId()).orElseThrow();
        exchange.setProperty(CHECKOUT_REQUEST, request);
        exchange.setProperty(PAYMENT_ATTEMPT, order.getPaymentAttempts());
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
