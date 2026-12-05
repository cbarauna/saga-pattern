package com.saga.camel.order.infrastructure;

import com.saga.camel.order.application.CheckoutRequest;
import com.saga.camel.order.application.CheckoutResponse;
import com.saga.camel.order.application.PendingRiskStore;
import com.saga.camel.order.application.RiskCallbackRequest;
import com.saga.camel.order.domain.Order;
import com.saga.camel.order.domain.OrderRepository;
import com.saga.camel.order.domain.OrderStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.apache.camel.ProducerTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/orders")
@Tag(name = "Orders", description = "Checkout saga entry point and order state")
public class OrderController {

    private final ProducerTemplate producerTemplate;
    private final OrderRepository orderRepository;
    private final PendingRiskStore pendingRiskStore;

    public OrderController(
            ProducerTemplate producerTemplate,
            OrderRepository orderRepository,
            PendingRiskStore pendingRiskStore
    ) {
        this.producerTemplate = producerTemplate;
        this.orderRepository = orderRepository;
        this.pendingRiskStore = pendingRiskStore;
    }

    @PostMapping("/checkout")
    @Operation(summary = "Start checkout", description = "Runs the saga until completion, failure or a pending risk decision.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Checkout confirmed"),
            @ApiResponse(responseCode = "202", description = "Checkout waiting for the risk webhook"),
            @ApiResponse(responseCode = "422", description = "Checkout rejected and compensated")
    })
    public ResponseEntity<CheckoutResponse> checkout(@RequestBody CheckoutRequest request) {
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
            OrderStatus status = orderRepository.findById(request.orderId())
                    .map(Order::getStatus)
                    .orElse(OrderStatus.CANCELLED);
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(new CheckoutResponse(
                            request.orderId(),
                            status,
                            "Checkout failed and compensated: " + ex.getMessage()
                    ));
        }
    }

    @PostMapping("/risk-webhook")
    @Operation(summary = "Resume checkout after risk decision", description = "Internal callback used by risk-service for a delayed bureau response.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Webhook processed; inspect the response status for the business outcome"),
            @ApiResponse(responseCode = "404", description = "No pending analysis exists for the order")
    })
    public ResponseEntity<CheckoutResponse> riskWebhook(@RequestBody RiskCallbackRequest callback) {
        return pendingRiskStore.remove(callback.orderId())
                .map(request -> continueAfterRisk(request, callback))
                .orElseGet(() -> ResponseEntity.notFound().build());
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

            producerTemplate.requestBody("direct:compensatePendingRisk", request);
            return ResponseEntity.ok(new CheckoutResponse(
                    request.orderId(),
                    OrderStatus.CANCELLED,
                    "Risk analysis rejected: " + callback.reason()
            ));
        } catch (Exception ex) {
            producerTemplate.requestBody("direct:compensatePendingRisk", request);
            return ResponseEntity.ok(new CheckoutResponse(
                    request.orderId(),
                    OrderStatus.CANCELLED,
                    "Checkout failed after risk approval and was compensated: " + ex.getMessage()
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
