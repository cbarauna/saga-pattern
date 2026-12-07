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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryListener;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.core.retry.Retryable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import java.time.Duration;

@RestController
@RequestMapping("/risk")
@Tag(name = "Risk", description = "Immediate and asynchronous bureau decisions")
public class RiskController {

    private static final Logger log = LoggerFactory.getLogger(RiskController.class);

    private final RiskAnalysisService service;
    private final RestClient restClient;
    private final Tracer tracer;
    private final RetryTemplate callbackRetry;

    // O RestClient.Builder do Spring Boot já vem instrumentado: a chamada ao callback
    // carrega o trace e o baggage (orderId) para o order-service.
    public RiskController(
            RiskAnalysisService service,
            RestClient.Builder restClientBuilder,
            Tracer tracer,
            @Value("${risk.callback.retry.max-attempts:3}") int maxAttempts,
            @Value("${risk.callback.retry.initial-delay:200ms}") Duration initialDelay
    ) {
        this.service = service;
        this.restClient = restClientBuilder.build();
        this.tracer = tracer;
        this.callbackRetry = callbackRetry(maxAttempts, initialDelay);
    }

    /**
     * Até {@code maxAttempts} tentativas no total, só para falhas temporárias:
     * erro de rede/timeout ou 5xx. Um 4xx é resposta definitiva e não é repetido.
     */
    private static RetryTemplate callbackRetry(int maxAttempts, Duration initialDelay) {
        RetryTemplate template = new RetryTemplate(RetryPolicy.builder()
                .maxRetries(Math.max(0, maxAttempts - 1))
                .delay(initialDelay)
                .multiplier(2)
                .includes(ResourceAccessException.class, HttpServerErrorException.class)
                .build());
        template.setRetryListener(new RetryListener() {
            @Override
            public void onRetryFailure(RetryPolicy policy, Retryable<?> retryable, Throwable throwable) {
                log.warn("Falha temporária ao repassar a decisão ao orquestrador; nova tentativa: {}",
                        throwable.getMessage());
            }
        });
        return template;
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
            @ApiResponse(responseCode = "404", description = "No pending analysis exists for the order"),
            @ApiResponse(responseCode = "502", description = "The orchestrator could not be reached after the retries; resend later")
    })
    public ResponseEntity<RiskAnalysisResponse> webhook(@RequestBody RiskWebhookRequest request) {
        // O webhook vem do bureau, fora do trace original: o orderId é recolocado como baggage aqui.
        try (BaggageInScope ignored = tracer.createBaggageInScope("orderId", request.orderId())) {
            return forwardDecision(request);
        }
    }

    private ResponseEntity<RiskAnalysisResponse> forwardDecision(RiskWebhookRequest request) {
        var pending = service.findPending(request.orderId());
        if (pending.isEmpty()) {
            log.warn("Webhook do bureau sem análise pendente para o pedido {}", request.orderId());
            return ResponseEntity.notFound().build();
        }
        log.info("Webhook do bureau para o pedido {}: aprovado={}; repassando ao orquestrador",
                request.orderId(), request.approved());
        try {
            callbackRetry.execute(() -> restClient.post()
                    .uri(pending.get().callbackUrl())
                    .body(request)
                    .retrieve()
                    .toBodilessEntity());
        } catch (RetryException ex) {
            // A análise continua pendente: o bureau pode reenviar o webhook mais tarde.
            log.error("Não foi possível repassar a decisão do pedido {} ao orquestrador: {}",
                    request.orderId(), ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
        }
        service.removePending(request.orderId());
        RiskStatus status = request.approved() ? RiskStatus.APPROVED : RiskStatus.REJECTED;
        return ResponseEntity.ok(new RiskAnalysisResponse(request.orderId(), status, request.reason()));
    }
}
