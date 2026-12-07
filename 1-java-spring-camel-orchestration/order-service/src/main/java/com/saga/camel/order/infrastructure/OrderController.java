package com.saga.camel.order.infrastructure;

import com.saga.camel.order.application.CheckoutRequest;
import com.saga.camel.order.application.CheckoutResponse;
import com.saga.camel.order.application.PendingRiskStore;
import com.saga.camel.order.application.RiskCallbackRequest;
import com.saga.camel.order.application.RiskRejectedException;
import com.saga.camel.order.domain.Order;
import com.saga.camel.order.domain.OrderRepository;
import com.saga.camel.order.domain.OrderStatus;
import io.micrometer.tracing.BaggageInScope;
import io.micrometer.tracing.Tracer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.apache.camel.ProducerTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/orders")
@Tag(name = "Orders", description = "Checkout saga entry point and order state")
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);
    static final String ORDER_ID_BAGGAGE = "orderId";

    private final ProducerTemplate producerTemplate;
    private final OrderRepository orderRepository;
    private final PendingRiskStore pendingRiskStore;
    private final Tracer tracer;

    public OrderController(
            ProducerTemplate producerTemplate,
            OrderRepository orderRepository,
            PendingRiskStore pendingRiskStore,
            Tracer tracer
    ) {
        this.producerTemplate = producerTemplate;
        this.orderRepository = orderRepository;
        this.pendingRiskStore = pendingRiskStore;
        this.tracer = tracer;
    }

    @PostMapping("/checkout")
    @Operation(summary = "Start checkout", description = "Runs the saga until completion, failure or a pending risk decision.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Checkout confirmed"),
            @ApiResponse(responseCode = "202", description = "Checkout waiting for the risk webhook"),
            @ApiResponse(responseCode = "409", description = "Order already cancelled"),
            @ApiResponse(responseCode = "422", description = "Checkout rejected (stock or payment) and compensated"),
            @ApiResponse(responseCode = "503", description = "A service stayed unavailable after the retries; order compensated")
    })
    public ResponseEntity<CheckoutResponse> checkout(@RequestBody CheckoutRequest request) {
        // O orderId entra como baggage: segue nos headers para os outros serviços e aparece em todos os logs.
        try (BaggageInScope ignored = tracer.createBaggageInScope(ORDER_ID_BAGGAGE, request.orderId())) {
            log.info("Checkout recebido para o pedido {}", request.orderId());
            return runCheckout(request);
        }
    }

    private ResponseEntity<CheckoutResponse> runCheckout(CheckoutRequest request) {
        try {
            producerTemplate.requestBody("direct:checkoutSaga", request);
            Order order = orderRepository.findById(request.orderId()).orElseThrow();
            HttpStatus responseStatus = order.getStatus() == OrderStatus.AWAITING_RISK
                    ? HttpStatus.ACCEPTED
                    : HttpStatus.OK;
            String message = order.getStatus() == OrderStatus.AWAITING_RISK
                    ? "Checkout waiting for risk analysis webhook"
                    : "Checkout completed successfully";
            return ResponseEntity.status(responseStatus).body(new CheckoutResponse(
                    order.getOrderId(),
                    order.getStatus(),
                    message
            ));
        } catch (Exception ex) {
            CheckoutFailure failure = logFailure(request.orderId(), ex);
            OrderStatus status = orderRepository.findById(request.orderId())
                    .map(Order::getStatus)
                    .orElse(OrderStatus.CANCELLED);
            return ResponseEntity.status(failure.status())
                    .body(new CheckoutResponse(request.orderId(), status, failure.customerMessage()));
        }
    }

    private CheckoutFailure logFailure(String orderId, Exception ex) {
        CheckoutFailure failure = CheckoutFailure.from(ex);
        if (failure.unexpected()) {
            log.error("Pedido {} cancelado e compensado: {}", orderId, failure.logReason(), ex);
        } else {
            log.warn("Pedido {} cancelado e compensado: {}", orderId, failure.logReason());
        }
        return failure;
    }

    @PostMapping("/risk-webhook")
    @Operation(summary = "Resume checkout after risk decision", description = "Internal callback used by risk-service for a delayed bureau response.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Webhook processed; inspect the response status for the business outcome"),
            @ApiResponse(responseCode = "202", description = "Repeated decision; the first one is still being applied"),
            @ApiResponse(responseCode = "404", description = "Unknown order")
    })
    public ResponseEntity<CheckoutResponse> riskWebhook(@RequestBody RiskCallbackRequest callback) {
        try (BaggageInScope ignored = tracer.createBaggageInScope(ORDER_ID_BAGGAGE, callback.orderId())) {
            log.info("Decisão de risco recebida para o pedido {}: aprovado={}", callback.orderId(), callback.approved());
            return pendingRiskStore.remove(callback.orderId())
                    .map(request -> continueAfterRisk(request, callback))
                    .orElseGet(() -> alreadyHandledWebhook(callback.orderId()));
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

    private ResponseEntity<CheckoutResponse> continueAfterRisk(
            CheckoutRequest request,
            RiskCallbackRequest callback
    ) {
        try {
            if (callback.approved()) {
                producerTemplate.requestBody("direct:resumeApprovedRisk", request);
                Order order = orderRepository.findById(request.orderId()).orElseThrow();
                return ResponseEntity.ok(new CheckoutResponse(
                        order.getOrderId(),
                        order.getStatus(),
                        "Risk approved and checkout completed"
                ));
            }

            log.warn("Pedido {} cancelado e compensado: análise de risco recusada", request.orderId());
            producerTemplate.requestBody("direct:compensatePendingRisk", request);
            // A recusa de risco não é revelada: a resposta pede outra forma de pagamento.
            return ResponseEntity.ok(new CheckoutResponse(
                    request.orderId(),
                    OrderStatus.CANCELLED,
                    CheckoutFailure.from(new RiskRejectedException(request.orderId(), callback.reason())).customerMessage()
            ));
        } catch (Exception ex) {
            CheckoutFailure failure = logFailure(request.orderId(), ex);
            producerTemplate.requestBody("direct:compensatePendingRisk", request);
            return ResponseEntity.ok(new CheckoutResponse(
                    request.orderId(),
                    OrderStatus.CANCELLED,
                    failure.customerMessage()
            ));
        }
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "Get order", description = "Returns the current in-memory state of an order.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Order found"),
            @ApiResponse(responseCode = "404", description = "Order not found")
    })
    public ResponseEntity<Order> getOrder(@PathVariable String orderId) {
        return orderRepository.findById(orderId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
