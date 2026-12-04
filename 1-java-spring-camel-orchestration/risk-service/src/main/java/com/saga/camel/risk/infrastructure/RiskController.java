package com.saga.camel.risk.infrastructure;

import com.saga.camel.risk.application.RiskAnalysisRequest;
import com.saga.camel.risk.application.RiskAnalysisResponse;
import com.saga.camel.risk.application.RiskStatus;
import com.saga.camel.risk.application.RiskWebhookRequest;
import com.saga.camel.risk.domain.RiskAnalysisService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

@RestController
@RequestMapping("/risk")
public class RiskController {

    private final RiskAnalysisService service;
    private final RestClient restClient;

    public RiskController(RiskAnalysisService service, RestClient.Builder restClientBuilder) {
        this.service = service;
        this.restClient = restClientBuilder.build();
    }

    @PostMapping("/analyze")
    public RiskAnalysisResponse analyze(@RequestBody RiskAnalysisRequest request) {
        return service.analyze(request);
    }

    @PostMapping("/webhook")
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
