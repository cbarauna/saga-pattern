package com.saga.camel.order;

import com.saga.camel.order.application.CheckoutRequest;
import com.saga.camel.order.application.CheckoutResponse;
import com.saga.camel.order.domain.OrderStatus;
import com.saga.camel.order.infrastructure.OrderController;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Orquestrador real contra serviços simulados num HttpServer local, para verificar
 * quando a saga repete uma chamada e o que responde ao cliente.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "saga.retry.max-attempts=3",
        "saga.retry.initial-delay-ms=10",
        "order.payment-method.expiry-check-interval=1h",
        "order.outbox.relay-interval=1h"
})
@Import(PostgresTestcontainersConfiguration.class)
class CheckoutRetryTest {

    private static final ServiceStubs STUBS = new ServiceStubs();

    @Autowired
    OrderController controller;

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
    void paymentSucceedsAfterTwoTemporaryFailures() {
        STUBS.respond("/payments/charge", 503, 503, 200);

        ResponseEntity<CheckoutResponse> response = checkout("r1");

        assertEquals(200, response.getStatusCode().value());
        assertEquals(OrderStatus.CONFIRMED, response.getBody().status());
        assertEquals(3, STUBS.calls("/payments/charge"));
        assertEquals(1, STUBS.calls("/inventory/reserve"));
        assertEquals(0, STUBS.calls("/inventory/release"));
    }

    @Test
    void paymentStillUnavailableAfterThreeAttemptsCancelsTheOrder() {
        STUBS.respond("/payments/charge", 503, 503, 503, 503);

        ResponseEntity<CheckoutResponse> response = checkout("r2");

        assertEquals(503, response.getStatusCode().value());
        assertEquals(OrderStatus.CANCELLED, response.getBody().status());
        assertEquals(3, STUBS.calls("/payments/charge"));
        STUBS.awaitCalls("/inventory/release", 1);
        assertEquals(1, STUBS.calls("/inventory/release"));
    }

    @Test
    void declinedPaymentIsNotRetriedAndWaitsForAnotherPaymentMethod() {
        STUBS.respond("/payments/charge", 422);

        ResponseEntity<CheckoutResponse> response = checkout("r3");

        assertEquals(202, response.getStatusCode().value());
        assertEquals(OrderStatus.AWAITING_PAYMENT_METHOD, response.getBody().status());
        assertEquals("The payment could not be completed. Try another payment method.", response.getBody().message());
        assertNotNull(response.getBody().paymentMethodUrl());
        assertEquals(1, STUBS.calls("/payments/charge"));
        assertEquals(0, STUBS.calls("/inventory/release"));
    }

    @Test
    void riskRejectionLooksLikeAnyPaymentFailureToTheCustomer() {
        STUBS.riskDecides("REJECTED");

        ResponseEntity<CheckoutResponse> response = checkout("r4");

        assertEquals(202, response.getStatusCode().value());
        assertEquals(OrderStatus.AWAITING_PAYMENT_METHOD, response.getBody().status());
        assertEquals("The payment could not be completed. Try another payment method.", response.getBody().message());
        assertFalse(response.getBody().message().toLowerCase().contains("risk"));
        assertEquals(0, STUBS.calls("/payments/charge"));
        assertEquals(0, STUBS.calls("/inventory/release"));
    }

    @Test
    void repeatedCheckoutForTheSameOrderIsRejected() {
        checkout("r5");

        ResponseEntity<CheckoutResponse> response = checkout("r5");

        assertEquals(409, response.getStatusCode().value());
        assertEquals(OrderStatus.CONFIRMED, response.getBody().status());
        assertEquals(1, STUBS.calls("/inventory/reserve"));
    }

    private ResponseEntity<CheckoutResponse> checkout(String orderId) {
        return controller.checkout(new CheckoutRequest(
                orderId, "PS5", 1, new BigDecimal("100.00"), false, false, false, null, orderId + "@customers.example"));
    }
}
