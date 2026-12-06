package com.saga.camel.inventory.infrastructure;

import com.saga.camel.inventory.domain.InventoryStockService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/inventory")
@Tag(name = "Inventory", description = "Stock reservation and compensation operations")
public class InventoryController {

    private static final Logger log = LoggerFactory.getLogger(InventoryController.class);

    private final InventoryStockService stockService;

    public InventoryController(InventoryStockService stockService) {
        this.stockService = stockService;
    }

    public record InventoryRequest(String orderId, String productId, int quantity) {
    }

    public record InventoryResponse(String orderId, String productId, String status, int availableStock) {
    }

    public record StockResponse(String productId, int availableStock) {
    }

    @PostMapping("/reserve")
    @Operation(summary = "Reserve stock", description = "Reserves the requested product quantity for an order.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stock reserved"),
            @ApiResponse(responseCode = "422", description = "Insufficient stock")
    })
    public ResponseEntity<InventoryResponse> reserve(@RequestBody InventoryRequest request) {
        boolean ok = stockService.reserve(request.productId(), request.quantity());
        int remaining = stockService.getAvailableStock(request.productId());
        if (!ok) {
            log.warn("Estoque insuficiente para o pedido {}: produto {}, quantidade {}, disponível {}",
                    request.orderId(), request.productId(), request.quantity(), remaining);
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(new InventoryResponse(
                    request.orderId(), request.productId(), "INSUFFICIENT_STOCK", remaining
            ));
        }
        log.info("Estoque reservado para o pedido {}: produto {}, quantidade {}, restante {}",
                request.orderId(), request.productId(), request.quantity(), remaining);
        return ResponseEntity.ok(new InventoryResponse(
                request.orderId(), request.productId(), "RESERVED", remaining
        ));
    }

    @PostMapping("/release")
    @Operation(summary = "Release stock", description = "Compensates a previous reservation by returning stock.")
    @ApiResponse(responseCode = "200", description = "Stock released")
    public ResponseEntity<InventoryResponse> release(@RequestBody InventoryRequest request) {
        int updated = stockService.release(request.productId(), request.quantity());
        log.info("Estoque devolvido para o pedido {}: produto {}, quantidade {}, disponível {}",
                request.orderId(), request.productId(), request.quantity(), updated);
        return ResponseEntity.ok(new InventoryResponse(
                request.orderId(), request.productId(), "RELEASED", updated
        ));
    }

    @GetMapping("/{productId}")
    @Operation(summary = "Get available stock")
    @ApiResponse(responseCode = "200", description = "Current product stock")
    public ResponseEntity<StockResponse> getStock(@PathVariable String productId) {
        return ResponseEntity.ok(new StockResponse(productId, stockService.getAvailableStock(productId)));
    }
}
