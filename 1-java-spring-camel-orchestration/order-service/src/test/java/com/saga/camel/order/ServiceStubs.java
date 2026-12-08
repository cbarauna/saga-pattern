package com.saga.camel.order;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** inventory, risk e payment simulados num HttpServer local, com respostas programáveis. */
public final class ServiceStubs {

    private final HttpServer server;
    private final Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
    private final Map<String, List<String>> bodies = new ConcurrentHashMap<>();
    private final Map<String, Queue<Integer>> statuses = new ConcurrentHashMap<>();
    private final Queue<String> riskDecisions = new ConcurrentLinkedQueue<>();

    public ServiceStubs() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            calls.computeIfAbsent(path, p -> new AtomicInteger()).incrementAndGet();
            bodies.computeIfAbsent(path, p -> new CopyOnWriteArrayList<>())
                    .add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Queue<Integer> queue = statuses.get(path);
            Integer queued = queue == null ? null : queue.poll();
            int status = queued == null ? 200 : queued;
            String body = "{}";
            if (path.equals("/risk/analyze")) {
                String decision = riskDecisions.poll();
                body = "{\"orderId\":\"x\",\"status\":\"" + (decision == null ? "APPROVED" : decision)
                        + "\",\"reason\":\"stub\"}";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    public void stop() {
        server.stop(0);
    }

    public void reset() {
        calls.clear();
        bodies.clear();
        statuses.clear();
        riskDecisions.clear();
    }

    public void respond(String path, Integer... codes) {
        statuses.put(path, new ConcurrentLinkedQueue<>(List.of(codes)));
    }

    public void riskDecides(String... decisions) {
        riskDecisions.addAll(List.of(decisions));
    }

    public int calls(String path) {
        return calls.getOrDefault(path, new AtomicInteger()).get();
    }

    public List<String> bodies(String path) {
        return bodies.getOrDefault(path, List.of());
    }

    public void awaitCalls(String path, int expected) {
        long deadline = System.currentTimeMillis() + 5_000;
        while (calls(path) < expected && System.currentTimeMillis() < deadline) {
            Thread.onSpinWait();
        }
    }
}
