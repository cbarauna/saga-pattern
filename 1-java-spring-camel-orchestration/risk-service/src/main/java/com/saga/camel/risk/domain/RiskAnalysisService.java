package com.saga.camel.risk.domain;

import com.saga.camel.risk.application.RiskAnalysisRequest;
import com.saga.camel.risk.application.RiskAnalysisResponse;
import com.saga.camel.risk.application.RiskStatus;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RiskAnalysisService {

    private final ConcurrentHashMap<String, PendingAnalysis> pending = new ConcurrentHashMap<>();

    public RiskAnalysisResponse analyze(RiskAnalysisRequest request) {
        if (request.simulateRiskPending()) {
            // putIfAbsent: um retry da mesma análise não troca o callback registrado.
            pending.putIfAbsent(request.orderId(), new PendingAnalysis(request.orderId(), request.callbackUrl()));
            return new RiskAnalysisResponse(request.orderId(), RiskStatus.PENDING, "Waiting for bureau webhook");
        }

        if (request.simulateRiskRejection()) {
            return new RiskAnalysisResponse(request.orderId(), RiskStatus.REJECTED, "Risk policy rejected the order");
        }

        return new RiskAnalysisResponse(request.orderId(), RiskStatus.APPROVED, "Risk analysis approved");
    }

    public Optional<PendingAnalysis> findPending(String orderId) {
        return Optional.ofNullable(pending.get(orderId));
    }

    public void removePending(String orderId) {
        pending.remove(orderId);
    }

    public record PendingAnalysis(String orderId, String callbackUrl) {
    }
}
