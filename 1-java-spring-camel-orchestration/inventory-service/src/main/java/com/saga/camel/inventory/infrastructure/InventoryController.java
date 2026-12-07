package com.saga.camel.inventory.infrastructure;

import com.saga.camel.inventory.domain.InventoryStockService;
import com.saga.camel.inventory.domain.ReleaseOutcome;
import com.saga.camel.inventory.domain.ReserveOutcome;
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
    @Operation(summary = "Reserve stock",
            description = "Reserves the requested product quantity for an order. Idempotent per orderId: "
                    + "repeating the call does not reserve again.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stock reserved (now or by an earlier call)"),
            @ApiResponse(responseCode = "409", description = "The order was already compensated"),
            @ApiResponse(responseCode = "422", description = "Insufficient stock or unknown product")
    })
    public ResponseEntity<InventoryResponse> reserve(@RequestBody InventoryRequest request) {
        ReserveOutcome outcome = stockService.reserve(request.orderId(), request.productId(), request.quantity());
        int available = stockService.getAvailableStock(request.productId());
        InventoryResponse body = new InventoryResponse(
                request.orderId(), request.productId(), outcome.name(), available);
        return switch (outcome) {
            case RESERVED -> {
                log.info("Estoque reservado para o pedido {}: produto {}, quantidade {}, restante {}",
                        request.orderId(), request.productId(), request.quantity(), available);
                yield ResponseEntity.ok(body);
            }
            case ALREADY_RESERVED -> {
                log.info("Pedido {} já tinha reserva; nada foi alterado", request.orderId());
                yield ResponseEntity.ok(body);
            }
            case INSUFFICIENT_STOCK -> {
                log.warn("Estoque insuficiente para o pedido {}: produto {}, quantidade {}, disponível {}",
                        request.orderId(), request.productId(), request.quantity(), available);
                yield ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(body);
            }
            case ALREADY_RELEASED -> {
                log.warn("Reserva recusada: o pedido {} já foi compensado", request.orderId());
                yield ResponseEntity.status(HttpStatus.CONFLICT).body(body);
            }
        };
    }

    @PostMapping("/release")
    @Operation(summary = "Release stock",
            description = "Compensates the order's reservation by returning the reserved quantity. "
                    + "Idempotent per orderId; without a reservation nothing is returned.")
    @ApiResponse(responseCode = "200", description = "Reservation released, already released, or nothing to release")
    public ResponseEntity<InventoryResponse> release(@RequestBody InventoryRequest request) {
        ReleaseOutcome outcome = stockService.release(request.orderId(), request.productId(), request.quantity());
        int available = stockService.getAvailableStock(request.productId());
        switch (outcome) {
            case RELEASED -> log.info("Estoque devolvido para o pedido {}: produto {}, disponível {}",
                    request.orderId(), request.productId(), available);
            case ALREADY_RELEASED -> log.info("Estoque do pedido {} já tinha sido devolvido", request.orderId());
            case NOTHING_TO_RELEASE -> log.info("Pedido {} não tinha reserva; nada a devolver", request.orderId());
        }
        return ResponseEntity.ok(new InventoryResponse(
                request.orderId(), request.productId(), outcome.name(), available));
    }

    @GetMapping("/{productId}")
    @Operation(summary = "Get available stock")
    @ApiResponse(responseCode = "200", description = "Current product stock")
    public ResponseEntity<StockResponse> getStock(@PathVariable String productId) {
        return ResponseEntity.ok(new StockResponse(productId, stockService.getAvailableStock(productId)));
    }
}
