package com.saga.rmq.risk.domain;

import com.saga.rmq.risk.application.RiskStatus;
import com.saga.rmq.risk.application.SagaEvent;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RiskAnalysisService {

    private final ConcurrentHashMap<String, SagaEvent> pending = new ConcurrentHashMap<>();

    public RiskStatus analyze(SagaEvent event) {
        if (event.simulateRiskPending()) {
            pending.put(event.orderId(), event);
            return RiskStatus.PENDING;
        }
        return event.simulateRiskRejection() ? RiskStatus.REJECTED : RiskStatus.APPROVED;
    }

    public Optional<SagaEvent> removePending(String orderId) {
        return Optional.ofNullable(pending.remove(orderId));
    }
}
