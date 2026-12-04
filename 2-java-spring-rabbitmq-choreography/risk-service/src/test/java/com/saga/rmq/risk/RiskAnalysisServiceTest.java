package com.saga.rmq.risk;

import com.saga.rmq.risk.application.RiskStatus;
import com.saga.rmq.risk.application.SagaEvent;
import com.saga.rmq.risk.domain.RiskAnalysisService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class RiskAnalysisServiceTest {

    private final RiskAnalysisService service = new RiskAnalysisService();

    @Test
    void shouldWaitForWebhookWhenAnalysisIsPending() {
        var event = new SagaEvent("ord-1", "PS5", 1, BigDecimal.TEN, false, true, false, null);

        assertEquals(RiskStatus.PENDING, service.analyze(event));
        assertEquals(event, service.removePending("ord-1").orElseThrow());
    }

    @Test
    void shouldRejectImmediatelyWhenRequested() {
        var event = new SagaEvent("ord-2", "PS5", 1, BigDecimal.TEN, false, false, true, null);

        assertEquals(RiskStatus.REJECTED, service.analyze(event));
        assertTrue(service.removePending("ord-2").isEmpty());
    }
}
