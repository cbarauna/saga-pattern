package com.saga.rmq.order.infrastructure;

import com.saga.rmq.order.application.CheckoutRequest;
import com.saga.rmq.order.application.SagaEvent;
import com.saga.rmq.order.domain.Order;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/orders")
@Tag(name = "Orders", description = "Event-driven checkout entry point and order state")
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);

    private final ConcurrentHashMap<String, Order> orders = new ConcurrentHashMap<>();
    private final RabbitTemplate rabbitTemplate;

    public OrderController(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @PostMapping("/checkout")
    @Operation(summary = "Start checkout", description = "Creates a pending order and publishes order.created.")
    @ApiResponse(responseCode = "202", description = "Order accepted for asynchronous processing")
    public ResponseEntity<Order> checkout(@RequestBody CheckoutRequest request) {
        Order order = new Order(request.orderId(), request.productId(), request.quantity(), request.amount());
        orders.put(order.getOrderId(), order);

        SagaEvent event = new SagaEvent(
                request.orderId(),
                request.productId(),
                request.quantity(),
                request.amount(),
                request.simulatePaymentFailure(),
                request.simulateRiskPending(),
                request.simulateRiskRejection(),
                null
        );
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, "order.created", event);
        log.info("Published order.created for orderId={}", request.orderId());

        return ResponseEntity.accepted().body(order);
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "Get order", description = "Returns the state updated asynchronously by saga events.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Order found"),
            @ApiResponse(responseCode = "404", description = "Order not found")
    })
    public ResponseEntity<Order> getOrder(@PathVariable String orderId) {
        Order order = orders.get(orderId);
        if (order == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(order);
    }

    @RabbitListener(queues = RabbitMQConfig.ORDER_COMPLETED_QUEUE)
    public void onPaymentCompleted(SagaEvent event) {
        Order order = orders.get(event.orderId());
        if (order != null) {
            order.confirm();
            log.info("Order {} CONFIRMED after payment.completed", event.orderId());
        }
    }

    @RabbitListener(queues = RabbitMQConfig.ORDER_RISK_PENDING_QUEUE)
    public void onRiskPending(SagaEvent event) {
        Order order = orders.get(event.orderId());
        if (order != null) {
            order.awaitRisk();
            log.info("Order {} AWAITING_RISK until bureau webhook", event.orderId());
        }
    }

    @RabbitListener(queues = RabbitMQConfig.ORDER_FAILED_QUEUE)
    public void onSagaFailed(SagaEvent event) {
        Order order = orders.get(event.orderId());
        if (order != null) {
            order.cancel();
            log.info("Order {} CANCELLED due to failure: {}", event.orderId(), event.reason());
        }
    }
}
