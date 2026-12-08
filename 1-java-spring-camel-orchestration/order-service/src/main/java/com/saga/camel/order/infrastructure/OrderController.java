package com.saga.camel.order.infrastructure;

import com.saga.camel.order.application.CheckoutRequest;
import com.saga.camel.order.application.CheckoutResponse;
import com.saga.camel.order.application.PaymentMethodRequest;
import com.saga.camel.order.application.PendingRiskStore;
import com.saga.camel.order.application.RiskCallbackRequest;
import com.saga.camel.order.domain.Order;
import com.saga.camel.order.domain.OrderRepository;
import com.saga.camel.order.domain.OrderStatus;
import io.micrometer.tracing.BaggageInScope;
import io.micrometer.tracing.Tracer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.apache.camel.ProducerTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.util.function.Supplier;

@RestController
@RequestMapping("/orders")
@Tag(name = "Orders", description = "Checkout saga entry point and order state")
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);
    static final String ORDER_ID_BAGGAGE = "orderId";

    private final ProducerTemplate producerTemplate;
    private final OrderRepository orderRepository;
    private final PendingRiskStore pendingRiskStore;
    private final PaymentLinkSigner paymentLinks;
    private final StockReleaser stockReleaser;
    private final Clock clock;
    private final Tracer tracer;

    public OrderController(
            ProducerTemplate producerTemplate,
            OrderRepository orderRepository,
            PendingRiskStore pendingRiskStore,
            PaymentLinkSigner paymentLinks,
            StockReleaser stockReleaser,
            Clock clock,
            Tracer tracer
    ) {
        this.producerTemplate = producerTemplate;
        this.orderRepository = orderRepository;
        this.pendingRiskStore = pendingRiskStore;
        this.paymentLinks = paymentLinks;
        this.stockReleaser = stockReleaser;
        this.clock = clock;
        this.tracer = tracer;
    }

    @PostMapping("/checkout")
    @Operation(summary = "Start checkout", description = "Runs the saga until completion, failure or a pending decision.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Checkout confirmed"),
            @ApiResponse(responseCode = "202", description = "Waiting for the risk webhook, or for another payment "
                    + "method (status AWAITING_PAYMENT_METHOD, with paymentMethodUrl)"),
            @ApiResponse(responseCode = "409", description = "An order with this id already exists"),
            @ApiResponse(responseCode = "422", description = "Checkout rejected (stock) and compensated"),
            @ApiResponse(responseCode = "503", description = "A service stayed unavailable after the retries; order compensated")
    })
    public ResponseEntity<CheckoutResponse> checkout(@RequestBody CheckoutRequest request) {
        // O orderId entra como baggage: segue nos headers para os outros serviços e aparece em todos os logs.
        return withOrderId(request.orderId(), () -> {
            log.info("Checkout recebido para o pedido {}", request.orderId());
            Order order = new Order(request.orderId(), request.productId(), request.quantity(), request.amount(),
                    request.customerEmail());
            if (!orderRepository.insert(order)) {
                log.warn("Checkout recusado: o pedido {} já existe", request.orderId());
                return orderRepository.findById(request.orderId())
                        .map(existing -> ResponseEntity.status(HttpStatus.CONFLICT).body(new CheckoutResponse(
                                existing.getOrderId(), existing.getStatus(), "An order with this id already exists.")))
                        .orElseGet(() -> ResponseEntity.status(HttpStatus.CONFLICT).build());
            }
            try {
                producerTemplate.requestBody("direct:checkoutSaga", request);
                return respond(request.orderId());
            } catch (Exception ex) {
                // A saga do Camel já compensou (estoque devolvido e pedido cancelado).
                return failed(request.orderId(), CheckoutFailure.from(ex), ex);
            }
        });
    }

    @PostMapping("/{orderId}/payment-method")
    @Operation(summary = "Change the payment method",
            description = "Retries the payment of an order in AWAITING_PAYMENT_METHOD with a new payment method. "
                    + "Requires the signed token from paymentMethodUrl; the new method goes through a new risk analysis.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Payment approved and order confirmed"),
            @ApiResponse(responseCode = "202", description = "Waiting for the risk webhook, or for another payment method"),
            @ApiResponse(responseCode = "403", description = "Invalid or expired token"),
            @ApiResponse(responseCode = "404", description = "Unknown order"),
            @ApiResponse(responseCode = "409", description = "Link already used or order no longer awaiting a payment method"),
            @ApiResponse(responseCode = "410", description = "The deadline to change the payment method has passed"),
            @ApiResponse(responseCode = "422", description = "Payment attempts exhausted; order cancelled")
    })
    public ResponseEntity<CheckoutResponse> changePaymentMethod(
            @PathVariable String orderId,
            @Parameter(description = "Signed token from paymentMethodUrl") @RequestParam String token,
            @RequestBody PaymentMethodRequest body
    ) {
        return withOrderId(orderId, () -> {
            Order order = orderRepository.findById(orderId).orElse(null);
            if (order == null) {
                return ResponseEntity.notFound().build();
            }
            Integer attempt = paymentLinks.verify(orderId, token).orElse(null);
            if (attempt == null) {
                log.warn("Link de troca de pagamento inválido ou expirado para o pedido {}", orderId);
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new CheckoutResponse(
                        orderId, order.getStatus(), "Invalid or expired payment link."));
            }
            if (!orderRepository.startNewPaymentAttempt(orderId, attempt, body.paymentMethod(), clock.instant())) {
                return paymentMethodNotAccepted(orderId, attempt);
            }
            log.info("Nova forma de pagamento recebida para o pedido {}: {}", orderId, body.paymentMethod());
            CheckoutRequest request = new CheckoutRequest(
                    orderId, order.getProductId(), order.getQuantity(), order.getAmount(),
                    Boolean.TRUE.equals(body.simulatePaymentFailure()),
                    Boolean.TRUE.equals(body.simulateRiskPending()),
                    Boolean.TRUE.equals(body.simulateRiskRejection()),
                    body.simulatePaymentTransientFailures(),
                    order.getCustomerEmail());
            try {
                producerTemplate.requestBody("direct:retryWithNewPaymentMethod", request);
                return respond(orderId);
            } catch (Exception ex) {
                return cancelOutsideSaga(orderId, ex);
            }
        });
    }

    @PostMapping("/risk-webhook")
    @Operation(summary = "Resume checkout after risk decision", description = "Internal callback used by risk-service for a delayed bureau response.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Webhook processed; inspect the response status for the business outcome"),
            @ApiResponse(responseCode = "202", description = "Repeated decision; the first one is still being applied"),
            @ApiResponse(responseCode = "404", description = "Unknown order")
    })
    public ResponseEntity<CheckoutResponse> riskWebhook(@RequestBody RiskCallbackRequest callback) {
        return withOrderId(callback.orderId(), () -> {
            log.info("Decisão de risco recebida para o pedido {}: aprovado={}", callback.orderId(), callback.approved());
            return pendingRiskStore.remove(callback.orderId())
                    .map(request -> continueAfterRisk(request, callback))
                    .orElseGet(() -> alreadyHandledWebhook(callback.orderId()));
        });
    }

    private ResponseEntity<CheckoutResponse> continueAfterRisk(CheckoutRequest request, RiskCallbackRequest callback) {
        try {
            producerTemplate.requestBody(
                    callback.approved() ? "direct:resumeApprovedRisk" : "direct:resumeRejectedRisk", request);
            return ResponseEntity.ok(respond(request.orderId()).getBody());
        } catch (Exception ex) {
            return ResponseEntity.ok(cancelOutsideSaga(request.orderId(), ex).getBody());
        }
    }

    /**
     * Webhook repetido (retry do risk-service): a decisão já foi aplicada ou está
     * sendo aplicada, então responde com o estado atual sem processar de novo.
     */
    private ResponseEntity<CheckoutResponse> alreadyHandledWebhook(String orderId) {
        return orderRepository.findById(orderId)
                .map(order -> {
                    log.info("Decisão de risco repetida para o pedido {}; estado atual {}", orderId, order.getStatus());
                    HttpStatus status = order.getStatus() == OrderStatus.AWAITING_RISK ? HttpStatus.ACCEPTED : HttpStatus.OK;
                    return ResponseEntity.status(status).body(new CheckoutResponse(
                            orderId, order.getStatus(), "Risk decision already received"));
                })
                .orElseGet(() -> {
                    log.warn("Nenhuma análise pendente para o pedido {}", orderId);
                    return ResponseEntity.notFound().build();
                });
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "Get order", description = "Returns the current state of an order.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Order found"),
            @ApiResponse(responseCode = "404", description = "Order not found")
    })
    public ResponseEntity<Order> getOrder(@PathVariable String orderId) {
        return orderRepository.findById(orderId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /** Resposta a partir do estado atual do pedido. */
    private ResponseEntity<CheckoutResponse> respond(String orderId) {
        Order order = orderRepository.findById(orderId).orElseThrow();
        return switch (order.getStatus()) {
            case CONFIRMED -> ResponseEntity.ok(new CheckoutResponse(
                    orderId, order.getStatus(), "Checkout completed successfully"));
            case AWAITING_RISK -> ResponseEntity.accepted().body(new CheckoutResponse(
                    orderId, order.getStatus(), "Checkout waiting for risk analysis webhook"));
            // Mesma mensagem para pagamento recusado e risco negado: a recusa de risco
            // não é revelada nem pode ser deduzida pela diferença entre as respostas.
            case AWAITING_PAYMENT_METHOD -> ResponseEntity.accepted().body(new CheckoutResponse(
                    orderId, order.getStatus(), CheckoutFailure.TRY_ANOTHER_PAYMENT,
                    paymentLinks.url(order), order.getPaymentMethodDeadline()));
            case PENDING -> ResponseEntity.accepted().body(new CheckoutResponse(
                    orderId, order.getStatus(), "Checkout in progress"));
            case CANCELLED -> ResponseEntity.unprocessableContent().body(new CheckoutResponse(
                    orderId, order.getStatus(), "The order was cancelled."));
        };
    }

    private ResponseEntity<CheckoutResponse> paymentMethodNotAccepted(String orderId, int tokenAttempt) {
        Order current = orderRepository.findById(orderId).orElseThrow();
        boolean expired = current.getStatus() == OrderStatus.CANCELLED
                || (current.getStatus() == OrderStatus.AWAITING_PAYMENT_METHOD
                && current.getPaymentAttempts() == tokenAttempt);
        if (expired) {
            log.warn("Troca de pagamento recusada: prazo do pedido {} expirou", orderId);
            return ResponseEntity.status(HttpStatus.GONE).body(new CheckoutResponse(
                    orderId, current.getStatus(), "The deadline to change the payment method has passed."));
        }
        log.warn("Troca de pagamento recusada: link do pedido {} já usado (estado {})", orderId, current.getStatus());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new CheckoutResponse(
                orderId, current.getStatus(),
                "This payment link was already used or the order is no longer awaiting a payment method."));
    }

    /**
     * Falha de vez numa continuação (fora da saga do Camel): cancela o pedido, marca o
     * estoque para devolução e tenta devolver na hora; se falhar, o job refaz.
     */
    private ResponseEntity<CheckoutResponse> cancelOutsideSaga(String orderId, Exception ex) {
        CheckoutFailure failure = CheckoutFailure.from(ex);
        orderRepository.cancelWithPendingStockRelease(orderId);
        orderRepository.findById(orderId).ifPresent(stockReleaser::release);
        return failed(orderId, failure, ex);
    }

    private ResponseEntity<CheckoutResponse> failed(String orderId, CheckoutFailure failure, Exception ex) {
        if (failure.unexpected()) {
            log.error("Pedido {} cancelado e compensado: {}", orderId, failure.logReason(), ex);
        } else {
            log.warn("Pedido {} cancelado e compensado: {}", orderId, failure.logReason());
        }
        OrderStatus status = orderRepository.findById(orderId).map(Order::getStatus).orElse(OrderStatus.CANCELLED);
        return ResponseEntity.status(failure.status())
                .body(new CheckoutResponse(orderId, status, failure.customerMessage()));
    }

    private <T> T withOrderId(String orderId, Supplier<T> action) {
        try (BaggageInScope ignored = tracer.createBaggageInScope(ORDER_ID_BAGGAGE, orderId)) {
            return action.get();
        }
    }
}
