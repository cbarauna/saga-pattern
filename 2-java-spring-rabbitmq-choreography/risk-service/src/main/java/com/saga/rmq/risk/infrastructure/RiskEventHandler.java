package com.saga.rmq.risk.infrastructure;

import com.saga.rmq.risk.application.RiskStatus;
import com.saga.rmq.risk.application.RiskWebhookRequest;
import com.saga.rmq.risk.application.SagaEvent;
import com.saga.rmq.risk.domain.RiskAnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/risk")
@Tag(name = "Risk", description = "Asynchronous bureau webhook for the choreographed saga")
public class RiskEventHandler {

    private static final Logger log = LoggerFactory.getLogger(RiskEventHandler.class);

    private final RiskAnalysisService service;
    private final RabbitTemplate rabbitTemplate;

    public RiskEventHandler(RiskAnalysisService service, RabbitTemplate rabbitTemplate) {
        this.service = service;
        this.rabbitTemplate = rabbitTemplate;
    }

    @RabbitListener(queues = RabbitMQConfig.INVENTORY_RESERVED_QUEUE)
    public void onInventoryReserved(SagaEvent event) {
        RiskStatus status = service.analyze(event);
        switch (status) {
            case PENDING -> publish("risk.pending", event.withReason("Waiting for bureau webhook"));
            case REJECTED -> publish("risk.rejected", event.withReason("Risk policy rejected the order"));
            case APPROVED -> publish("risk.approved", event.withReason(null));
        }
        log.info("Risk analysis {} for orderId={}", status, event.orderId());
    }

    @PostMapping("/webhook")
    @Operation(summary = "Receive bureau webhook", description = "Publishes risk.approved or risk.rejected for a pending order.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Final risk event published"),
            @ApiResponse(responseCode = "404", description = "No pending analysis exists for the order")
    })
    public ResponseEntity<SagaEvent> webhook(@RequestBody RiskWebhookRequest request) {
        return service.removePending(request.orderId())
                .map(event -> {
                    SagaEvent completed = event.withReason(request.reason());
                    publish(request.approved() ? "risk.approved" : "risk.rejected", completed);
                    return ResponseEntity.ok(completed);
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private void publish(String routingKey, SagaEvent event) {
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, routingKey, event);
    }
}
