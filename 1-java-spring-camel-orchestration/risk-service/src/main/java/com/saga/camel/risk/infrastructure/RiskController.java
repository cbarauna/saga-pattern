package com.saga.camel.risk.infrastructure;

import com.saga.camel.risk.application.RiskAnalysisRequest;
import com.saga.camel.risk.application.RiskAnalysisResponse;
import com.saga.camel.risk.application.RiskStatus;
import com.saga.camel.risk.application.RiskWebhookRequest;
import com.saga.camel.risk.domain.RiskAnalysisService;
import io.micrometer.tracing.BaggageInScope;
import io.micrometer.tracing.Tracer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

@RestController
@RequestMapping("/risk")
@Tag(name = "Risk", description = "Immediate and asynchronous bureau decisions")
public class RiskController {

    private static final Logger log = LoggerFactory.getLogger(RiskController.class);

    private final RiskAnalysisService service;
    private final RestClient restClient;
    private final Tracer tracer;

    // O RestClient.Builder do Spring Boot já vem instrumentado: a chamada ao callback
    // carrega o trace e o baggage (orderId) para o order-service.
    public RiskController(RiskAnalysisService service, RestClient.Builder restClientBuilder, Tracer tracer) {
        this.service = service;
        this.restClient = restClientBuilder.build();
        this.tracer = tracer;
    }

    @PostMapping("/analyze")
    @Operation(summary = "Analyze checkout risk", description = "Returns APPROVED, REJECTED or PENDING and stores the callback URL for pending decisions.")
    @ApiResponse(responseCode = "200", description = "Risk decision accepted")
    public RiskAnalysisResponse analyze(@RequestBody RiskAnalysisRequest request) {
        RiskAnalysisResponse response = service.analyze(request);
        log.info("Análise de risco do pedido {}: {}", request.orderId(), response.status());
        return response;
    }

    @PostMapping("/webhook")
    @Operation(summary = "Receive bureau webhook", description = "Forwards a delayed decision to the callback registered by the orchestrator.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Decision forwarded"),
            @ApiResponse(responseCode = "404", description = "No pending analysis exists for the order")
    })
    public ResponseEntity<RiskAnalysisResponse> webhook(@RequestBody RiskWebhookRequest request) {
        // O webhook vem do bureau, fora do trace original: o orderId é recolocado como baggage aqui.
        try (BaggageInScope ignored = tracer.createBaggageInScope("orderId", request.orderId())) {
            return forwardDecision(request);
        }
    }

    private ResponseEntity<RiskAnalysisResponse> forwardDecision(RiskWebhookRequest request) {
        return service.findPending(request.orderId())
                .map(pending -> {
                    log.info("Webhook do bureau para o pedido {}: aprovado={}; repassando ao orquestrador",
                            request.orderId(), request.approved());
                    restClient.post()
                            .uri(pending.callbackUrl())
                            .body(request)
                            .retrieve()
                            .toBodilessEntity();
                    service.removePending(request.orderId());
                    RiskStatus status = request.approved() ? RiskStatus.APPROVED : RiskStatus.REJECTED;
                    return ResponseEntity.ok(new RiskAnalysisResponse(request.orderId(), status, request.reason()));
                })
                .orElseGet(() -> {
                    log.warn("Webhook do bureau sem análise pendente para o pedido {}", request.orderId());
                    return ResponseEntity.notFound().build();
                });
    }
}
