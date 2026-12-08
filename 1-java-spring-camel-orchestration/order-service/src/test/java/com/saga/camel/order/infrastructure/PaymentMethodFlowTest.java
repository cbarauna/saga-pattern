package com.saga.camel.order.infrastructure;

import com.saga.camel.order.PostgresTestcontainersConfiguration;
import com.saga.camel.order.ServiceStubs;
import com.saga.camel.order.application.CheckoutRequest;
import com.saga.camel.order.application.CheckoutResponse;
import com.saga.camel.order.application.PaymentMethodRequest;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fluxo AWAITING_PAYMENT_METHOD: link assinado, nova tentativa, limite de tentativas e expiração. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "saga.retry.initial-delay-ms=10",
        "order.payment-method.max-attempts=3",
        "order.payment-method.expiry-check-interval=1h",
        "order.outbox.relay-interval=1h",
        "order.payment-method.public-url=https://shop.example"
})
@Import(PostgresTestcontainersConfiguration.class)
class PaymentMethodFlowTest {

    private static final ServiceStubs STUBS = new ServiceStubs();

    @Autowired
    OrderController controller;

    @Autowired
    PaymentMethodExpiryJob expiryJob;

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
    void newPaymentMethodConfirmsTheOrderAndTheLinkCannotBeReused() {
        STUBS.respond("/payments/charge", 422, 200);
        CheckoutResponse declined = checkout("p1").getBody();
        assertTrue(declined.paymentMethodUrl().startsWith("https://shop.example/orders/p1/payment-method?token="));

        ResponseEntity<CheckoutResponse> retried = changePaymentMethod("p1", token(declined), newMethod());

        assertEquals(200, retried.getStatusCode().value());
        assertEquals(OrderStatus.CONFIRMED, retried.getBody().status());
        assertEquals(2, STUBS.calls("/risk/analyze"), "a nova forma de pagamento passa por nova análise de risco");
        assertTrue(STUBS.bodies("/payments/charge").get(0).contains("\"paymentAttemptId\":\"p1-1\""));
        assertTrue(STUBS.bodies("/payments/charge").get(1).contains("\"paymentAttemptId\":\"p1-2\""));
        assertEquals(0, STUBS.calls("/inventory/release"));

        assertEquals(409, changePaymentMethod("p1", token(declined), newMethod()).getStatusCode().value());
    }

    @Test
    void riskRejectionAlsoAcceptsANewPaymentMethod() {
        STUBS.riskDecides("REJECTED", "APPROVED");
        CheckoutResponse rejected = checkout("p2").getBody();
        assertEquals(OrderStatus.AWAITING_PAYMENT_METHOD, rejected.status());

        ResponseEntity<CheckoutResponse> retried = changePaymentMethod("p2", token(rejected), newMethod());

        assertEquals(OrderStatus.CONFIRMED, retried.getBody().status());
        assertEquals(1, STUBS.calls("/payments/charge"));
    }

    @Test
    void tamperedOrForeignTokenIsRejected() {
        STUBS.respond("/payments/charge", 422);
        CheckoutResponse declined = checkout("p3").getBody();
        String token = token(declined);
        String tampered = "2" + token.substring(1);

        assertEquals(403, changePaymentMethod("p3", tampered, newMethod()).getStatusCode().value());
        assertEquals(403, changePaymentMethod("p3", "garbage", newMethod()).getStatusCode().value());

        STUBS.respond("/payments/charge", 422);
        checkout("p3-other");
        assertEquals(403, changePaymentMethod("p3-other", token, newMethod()).getStatusCode().value());
    }

    @Test
    void orderIsCancelledWhenAllPaymentAttemptsFail() {
        STUBS.respond("/payments/charge", 422, 422, 422);
        CheckoutResponse first = checkout("p4").getBody();
        CheckoutResponse second = changePaymentMethod("p4", token(first), newMethod()).getBody();
        assertEquals(OrderStatus.AWAITING_PAYMENT_METHOD, second.status());
        assertNotEquals(first.paymentMethodUrl(), second.paymentMethodUrl());

        ResponseEntity<CheckoutResponse> third = changePaymentMethod("p4", token(second), newMethod());

        assertEquals(422, third.getStatusCode().value());
        assertEquals(OrderStatus.CANCELLED, third.getBody().status());
        assertEquals("The payment could not be completed and the order was cancelled.", third.getBody().message());
        assertEquals(1, STUBS.calls("/inventory/release"));
        assertFalse(stockReleasePending("p4"));
    }

    @Test
    void expiredOrdersAreCancelledAndTheirStockReleased() {
        STUBS.respond("/payments/charge", 422);
        CheckoutResponse declined = checkout("p5").getBody();
        jdbc.sql("UPDATE orders SET payment_method_deadline = now() - interval '1 second' WHERE order_id = 'p5'")
                .update();

        expiryJob.run();

        assertEquals(OrderStatus.CANCELLED, controller.getOrder("p5").getBody().getStatus());
        assertEquals(1, STUBS.calls("/inventory/release"));
        assertFalse(stockReleasePending("p5"));
        assertEquals(410, changePaymentMethod("p5", token(declined), newMethod()).getStatusCode().value());
    }

    @Test
    void failedStockReleaseIsRetriedByTheJob() {
        STUBS.respond("/payments/charge", 422);
        checkout("p6");
        jdbc.sql("UPDATE orders SET payment_method_deadline = now() - interval '1 second' WHERE order_id = 'p6'")
                .update();
        STUBS.respond("/inventory/release", 503, 503, 503);

        expiryJob.run();
        assertTrue(stockReleasePending("p6"));

        expiryJob.run();
        assertFalse(stockReleasePending("p6"));
    }

    private ResponseEntity<CheckoutResponse> checkout(String orderId) {
        return controller.checkout(new CheckoutRequest(
                orderId, "PS5", 1, new BigDecimal("100.00"), false, false, false, null, orderId + "@customers.example"));
    }

    private ResponseEntity<CheckoutResponse> changePaymentMethod(String orderId, String token, PaymentMethodRequest body) {
        return controller.changePaymentMethod(orderId, token, body);
    }

    private static PaymentMethodRequest newMethod() {
        return new PaymentMethodRequest("PIX", null, null, null, null);
    }

    private static String token(CheckoutResponse response) {
        return response.paymentMethodUrl().substring(response.paymentMethodUrl().indexOf("token=") + 6);
    }

    private boolean stockReleasePending(String orderId) {
        return jdbc.sql("SELECT stock_release_pending FROM orders WHERE order_id = :id")
                .param("id", orderId).query(Boolean.class).single();
    }
}
