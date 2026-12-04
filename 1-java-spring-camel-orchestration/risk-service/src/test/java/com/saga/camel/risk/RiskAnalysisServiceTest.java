package com.saga.camel.risk;

import com.saga.camel.risk.application.RiskAnalysisRequest;
import com.saga.camel.risk.application.RiskStatus;
import com.saga.camel.risk.domain.RiskAnalysisService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class RiskAnalysisServiceTest {

    private final RiskAnalysisService service = new RiskAnalysisService();

    @Test
    void shouldReturnImmediateApproval() {
        var response = service.analyze(new RiskAnalysisRequest(
                "ord-1", BigDecimal.TEN, false, false, "http://callback"
        ));

        assertEquals(RiskStatus.APPROVED, response.status());
        assertTrue(service.findPending("ord-1").isEmpty());
    }

    @Test
    void shouldStorePendingAnalysisUntilWebhook() {
        var response = service.analyze(new RiskAnalysisRequest(
                "ord-2", BigDecimal.TEN, true, false, "http://callback"
        ));

        assertEquals(RiskStatus.PENDING, response.status());
        assertEquals("http://callback", service.findPending("ord-2").orElseThrow().callbackUrl());
    }
}
