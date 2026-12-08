package com.saga.camel.order.infrastructure;

import com.saga.camel.order.PostgresTestcontainersConfiguration;
import com.saga.camel.order.ServiceStubs;
import com.saga.camel.order.application.CheckoutRequest;
import com.saga.camel.order.application.CheckoutResponse;
import com.saga.camel.order.application.RiskCallbackRequest;
import com.saga.camel.order.domain.OrderStatus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Prazo do AWAITING_RISK: sem resposta do bureau, o pedido é cancelado e o estoque devolvido. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "saga.retry.initial-delay-ms=10",
        "order.risk-decision.timeout=10m",
        "order.payment-method.expiry-check-interval=1h",
        "order.outbox.relay-interval=1h"
})
@Import(PostgresTestcontainersConfiguration.class)
class RiskDecisionTimeoutTest {

    private static final ServiceStubs STUBS = new ServiceStubs();

    @Autowired
    OrderController controller;

    @Autowired
    OrderExpiryJob expiryJob;

    @Autowired
    JdbcClient jdbc;

    @DynamicPropertySource
    static void serviceUrls(DynamicPropertyRegistry registry) {
        registry.add("inventory.service.url", STUBS::baseUrl);
        registry.add("payment.service.url", STUBS::baseUrl);
        registry.add("risk.service.url", STUBS::baseUrl);
    }

    @AfterAll
    static void stopStubs() {
        STUBS.stop();
    }

    @BeforeEach
    void reset() {
        STUBS.reset();
    }

    @Test
    void orderWithoutRiskDecisionIsCancelledAfterTheDeadline() {
        STUBS.riskDecides("PENDING");
        assertEquals(OrderStatus.AWAITING_RISK, checkout("r1").getBody().status());
        pendingFor("r1", "11 minutes");

        expiryJob.run();

        assertEquals(OrderStatus.CANCELLED, controller.getOrder("r1").getBody().getStatus());
        assertEquals(1, STUBS.calls("/inventory/release"));
        assertFalse(stockReleasePending("r1"));
        assertEquals(0, pendingRiskCheckouts("r1"));
        assertEquals(1, cancelledEvents("r1"));
    }

    @Test
    void lateWebhookDoesNotResumeAnExpiredOrder() {
        STUBS.riskDecides("PENDING");
        checkout("r2");
        pendingFor("r2", "11 minutes");
        expiryJob.run();

        ResponseEntity<CheckoutResponse> late = controller.riskWebhook(
                new RiskCallbackRequest("r2", true, "Approved by bureau"));

        assertEquals(200, late.getStatusCode().value());
        assertEquals(OrderStatus.CANCELLED, late.getBody().status());
        assertEquals(0, STUBS.calls("/payments/charge"), "pedido expirado não é cobrado");
    }

    @Test
    void orderStillWithinTheDeadlineKeepsWaitingAndCanBeResumed() {
        STUBS.riskDecides("PENDING");
        checkout("r3");
        pendingFor("r3", "9 minutes");

        expiryJob.run();

        assertEquals(OrderStatus.AWAITING_RISK, controller.getOrder("r3").getBody().getStatus());
        assertEquals(0, STUBS.calls("/inventory/release"));

        ResponseEntity<CheckoutResponse> resumed = controller.riskWebhook(
                new RiskCallbackRequest("r3", true, "Approved by bureau"));
        assertEquals(OrderStatus.CONFIRMED, resumed.getBody().status());
    }

    private ResponseEntity<CheckoutResponse> checkout(String orderId) {
        return controller.checkout(new CheckoutRequest(
                orderId, "PS5", 1, new BigDecimal("100.00"), false, true, false, null, orderId + "@customers.example"));
    }

    /** Simula uma análise pendente há algum tempo, sem esperar o relógio. */
    private void pendingFor(String orderId, String interval) {
        jdbc.sql("UPDATE pending_risk_checkouts SET created_at = now() - CAST(:interval AS INTERVAL) WHERE order_id = :id")
                .param("interval", interval).param("id", orderId).update();
    }

    private boolean stockReleasePending(String orderId) {
        return jdbc.sql("SELECT stock_release_pending FROM orders WHERE order_id = :id")
                .param("id", orderId).query(Boolean.class).single();
    }

    private int pendingRiskCheckouts(String orderId) {
        return jdbc.sql("SELECT count(*) FROM pending_risk_checkouts WHERE order_id = :id")
                .param("id", orderId).query(Integer.class).single();
    }

    private int cancelledEvents(String orderId) {
        return jdbc.sql("SELECT count(*) FROM outbox_events WHERE order_id = :id AND type = 'order.cancelled'")
                .param("id", orderId).query(Integer.class).single();
    }
}
