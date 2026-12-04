package com.saga.camel.order.application;

import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class PendingRiskStore {

    private final ConcurrentHashMap<String, CheckoutRequest> pending = new ConcurrentHashMap<>();

    public void save(CheckoutRequest request) {
        pending.put(request.orderId(), request);
    }

    public Optional<CheckoutRequest> remove(String orderId) {
        return Optional.ofNullable(pending.remove(orderId));
    }
}
