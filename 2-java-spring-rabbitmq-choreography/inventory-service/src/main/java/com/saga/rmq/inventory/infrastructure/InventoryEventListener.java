package com.saga.rmq.inventory.infrastructure;

import com.saga.rmq.inventory.application.SagaEvent;
import com.saga.rmq.inventory.domain.InventoryStockService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/inventory")
@Tag(name = "Inventory", description = "Read-only HTTP view of event-driven stock")
public class InventoryEventListener {

    private static final Logger log = LoggerFactory.getLogger(InventoryEventListener.class);

    private final InventoryStockService stockService;
    private final RabbitTemplate rabbitTemplate;

    public InventoryEventListener(InventoryStockService stockService, RabbitTemplate rabbitTemplate) {
        this.stockService = stockService;
        this.rabbitTemplate = rabbitTemplate;
    }

    public record StockResponse(String productId, int availableStock) {
    }

    @RabbitListener(queues = RabbitMQConfig.ORDER_CREATED_QUEUE)
    public void onOrderCreated(SagaEvent event) {
        boolean reserved = stockService.reserve(event.productId(), event.quantity());
        if (reserved) {
            log.info("Reserved {} units of {} for orderId={}. Remaining={}",
                    event.quantity(), event.productId(), event.orderId(),
                    stockService.getAvailableStock(event.productId()));
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, "inventory.reserved", event);
        } else {
            log.warn("Insufficient stock for orderId={}, productId={}", event.orderId(), event.productId());
            SagaEvent failed = new SagaEvent(
                    event.orderId(),
                    event.productId(),
                    event.quantity(),
                    event.amount(),
                    event.simulatePaymentFailure(),
                    event.simulateRiskPending(),
                    event.simulateRiskRejection(),
                    "Insufficient stock"
            );
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, "inventory.failed", failed);
        }
    }

    @RabbitListener(queues = RabbitMQConfig.PAYMENT_FAILED_QUEUE)
    public void onCompensationRequired(SagaEvent event) {
        int restored = stockService.release(event.productId(), event.quantity());
        log.info("Compensated inventory for orderId={}: restored {} units of {}. Available={}",
                event.orderId(), event.quantity(), event.productId(), restored);
    }

    @GetMapping("/{productId}")
    @Operation(summary = "Get available stock", description = "Returns stock after asynchronous reservations and compensations.")
    @ApiResponse(responseCode = "200", description = "Current product stock")
    public ResponseEntity<StockResponse> getStock(@PathVariable String productId) {
        return ResponseEntity.ok(new StockResponse(productId, stockService.getAvailableStock(productId)));
    }
}
