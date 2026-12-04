package com.saga.camel.inventory.domain;

import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class InventoryStockService {

    private final ConcurrentHashMap<String, Integer> stock = new ConcurrentHashMap<>();

    public InventoryStockService() {
        stock.put("PS5", 5);
    }

    public boolean reserve(String productId, int quantity) {
        if (quantity <= 0) {
            return false;
        }
        AtomicBoolean reserved = new AtomicBoolean(false);
        stock.computeIfPresent(productId, (key, current) -> {
            if (current >= quantity) {
                reserved.set(true);
                return current - quantity;
            }
            return current;
        });
        return reserved.get();
    }

    public int release(String productId, int quantity) {
        if (quantity <= 0) {
            return getAvailableStock(productId);
        }
        return stock.merge(productId, quantity, Integer::sum);
    }

    public int getAvailableStock(String productId) {
        return stock.getOrDefault(productId, 0);
    }
}
