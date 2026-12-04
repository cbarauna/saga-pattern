package com.saga.camel.inventory.infrastructure;

import com.saga.camel.inventory.domain.InventoryStockService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/inventory")
public class InventoryController {

    private final InventoryStockService stockService;

    public InventoryController(InventoryStockService stockService) {
        this.stockService = stockService;
    }

    public record InventoryRequest(String orderId, String productId, int quantity) {
    }

    @PostMapping("/reserve")
    public ResponseEntity<Map<String, Object>> reserve(@RequestBody InventoryRequest request) {
        boolean ok = stockService.reserve(request.productId(), request.quantity());
        int remaining = stockService.getAvailableStock(request.productId());
        if (!ok) {
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(Map.of(
                    "orderId", request.orderId(),
                    "productId", request.productId(),
                    "status", "INSUFFICIENT_STOCK",
                    "availableStock", remaining
            ));
        }
        return ResponseEntity.ok(Map.of(
                "orderId", request.orderId(),
                "productId", request.productId(),
                "status", "RESERVED",
                "availableStock", remaining
        ));
    }

    @PostMapping("/release")
    public ResponseEntity<Map<String, Object>> release(@RequestBody InventoryRequest request) {
        int updated = stockService.release(request.productId(), request.quantity());
        return ResponseEntity.ok(Map.of(
                "orderId", request.orderId(),
                "productId", request.productId(),
                "status", "RELEASED",
                "availableStock", updated
        ));
    }

    @GetMapping("/{productId}")
    public ResponseEntity<Map<String, Object>> getStock(@PathVariable String productId) {
        return ResponseEntity.ok(Map.of(
                "productId", productId,
                "availableStock", stockService.getAvailableStock(productId)
        ));
    }
}
