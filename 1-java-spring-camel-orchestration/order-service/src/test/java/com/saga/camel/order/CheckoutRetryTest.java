package com.saga.camel.order;

import com.saga.camel.order.application.CheckoutRequest;
import com.saga.camel.order.application.CheckoutResponse;
import com.saga.camel.order.domain.OrderStatus;
import com.saga.camel.order.infrastructure.OrderController;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Orquestrador real contra serviços simulados num HttpServer local, para verificar
 * quando a saga repete uma chamada e o que responde ao cliente.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "saga.retry.max-attempts=3",
        "saga.retry.initial-delay-ms=10"
})
class CheckoutRetryTest {

    private static final HttpServer STUBS = startStubs();
    private static final Map<String, AtomicInteger> CALLS = new ConcurrentHashMap<>();
    private static final Map<String, Queue<Integer>> STATUSES = new ConcurrentHashMap<>();
    private static volatile String riskStatus = "APPROVED";

    @Autowired
    OrderController controller;

    @DynamicPropertySource
    static void serviceUrls(DynamicPropertyRegistry registry) {
        String base = "http://localhost:" + STUBS.getAddress().getPort();
        registry.add("inventory.service.url", () -> base);
        registry.add("payment.service.url", () -> base);
        registry.add("risk.service.url", () -> base);
    }

    @AfterAll
    static void stopStubs() {
        STUBS.stop(0);
    }

    @BeforeEach
    void reset() {
        CALLS.clear();
        STATUSES.clear();
        riskStatus = "APPROVED";
    }

    @Test
    void paymentSucceedsAfterTwoTemporaryFailures() {
        paymentResponds(503, 503, 200);

        ResponseEntity<CheckoutResponse> response = checkout("r1");

        assertEquals(200, response.getStatusCode().value());
        assertEquals(OrderStatus.CONFIRMED, response.getBody().status());
        assertEquals(3, calls("/payments/charge"));
        assertEquals(1, calls("/inventory/reserve"));
        assertEquals(0, calls("/inventory/release"));
    }

    @Test
    void paymentStillUnavailableAfterThreeAttemptsCancelsTheOrder() {
        paymentResponds(503, 503, 503, 503);

        ResponseEntity<CheckoutResponse> response = checkout("r2");

        assertEquals(503, response.getStatusCode().value());
        assertEquals(OrderStatus.CANCELLED, response.getBody().status());
        assertEquals(3, calls("/payments/charge"));
        awaitCalls("/inventory/release", 1);
    }

    @Test
    void declinedPaymentIsNotRetried() {
        paymentResponds(422);

        ResponseEntity<CheckoutResponse> response = checkout("r3");

        assertEquals(422, response.getStatusCode().value());
        assertEquals("Payment declined. Try another payment method.", response.getBody().message());
        assertEquals(1, calls("/payments/charge"));
    }

    @Test
    void riskRejectionIsNotRevealedToTheCustomer() {
        riskStatus = "REJECTED";

        ResponseEntity<CheckoutResponse> response = checkout("r4");

        assertEquals(422, response.getStatusCode().value());
        assertEquals("The payment could not be completed. Try another payment method.", response.getBody().message());
        assertFalse(response.getBody().message().toLowerCase().contains("risk"));
        assertEquals(1, calls("/risk/analyze"));
        assertEquals(0, calls("/payments/charge"));
    }

    private ResponseEntity<CheckoutResponse> checkout(String orderId) {
        return controller.checkout(new CheckoutRequest(
                orderId, "PS5", 1, new BigDecimal("100.00"), false, false, false, null));
    }

    private static void paymentResponds(Integer... statuses) {
        STATUSES.put("/payments/charge", new ConcurrentLinkedQueue<>(java.util.List.of(statuses)));
    }

    private static int calls(String path) {
        return CALLS.getOrDefault(path, new AtomicInteger()).get();
    }

    private static void awaitCalls(String path, int expected) {
        long deadline = System.currentTimeMillis() + 5_000;
        while (calls(path) < expected && System.currentTimeMillis() < deadline) {
            Thread.onSpinWait();
        }
        assertEquals(expected, calls(path));
    }

    private static HttpServer startStubs() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                CALLS.computeIfAbsent(path, p -> new AtomicInteger()).incrementAndGet();
                Queue<Integer> queue = STATUSES.get(path);
                Integer queued = queue == null ? null : queue.poll();
                int status = queued == null ? 200 : queued;
                String body = path.equals("/risk/analyze")
                        ? "{\"orderId\":\"x\",\"status\":\"" + riskStatus + "\",\"reason\":\"stub\"}"
                        : "{}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
