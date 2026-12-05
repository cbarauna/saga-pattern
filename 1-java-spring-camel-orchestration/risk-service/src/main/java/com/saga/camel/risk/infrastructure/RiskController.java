package com.saga.camel.risk.infrastructure;

import com.saga.camel.risk.application.RiskAnalysisRequest;
import com.saga.camel.risk.application.RiskAnalysisResponse;
import com.saga.camel.risk.application.RiskStatus;
import com.saga.camel.risk.application.RiskWebhookRequest;
import com.saga.camel.risk.domain.RiskAnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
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

    private final RiskAnalysisService service;
    private final RestClient restClient;

    public RiskController(RiskAnalysisService service) {
        this.service = service;
        this.restClient = RestClient.create();
    }

    @PostMapping("/analyze")
    @Operation(summary = "Analyze checkout risk", description = "Returns APPROVED, REJECTED or PENDING and stores the callback URL for pending decisions.")
    @ApiResponse(responseCode = "200", description = "Risk decision accepted")
    public RiskAnalysisResponse analyze(@RequestBody RiskAnalysisRequest request) {
        return service.analyze(request);
    }

    @PostMapping("/webhook")
    @Operation(summary = "Receive bureau webhook", description = "Forwards a delayed decision to the callback registered by the orchestrator.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Decision forwarded"),
            @ApiResponse(responseCode = "404", description = "No pending analysis exists for the order")
    })
    public ResponseEntity<RiskAnalysisResponse> webhook(@RequestBody RiskWebhookRequest request) {
        return service.findPending(request.orderId())
                .map(pending -> {
                    restClient.post()
                            .uri(pending.callbackUrl())
                            .body(request)
                            .retrieve()
                            .toBodilessEntity();
                    service.removePending(request.orderId());
                    RiskStatus status = request.approved() ? RiskStatus.APPROVED : RiskStatus.REJECTED;
                    return ResponseEntity.ok(new RiskAnalysisResponse(request.orderId(), status, request.reason()));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
