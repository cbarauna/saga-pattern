package com.saga.camel.payment.infrastructure;

import com.saga.camel.payment.domain.PaymentProcessor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/payments")
@Tag(name = "Payments", description = "Payment processing after risk approval")
public class PaymentController {

    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);

    private final PaymentProcessor paymentProcessor;

    public PaymentController(PaymentProcessor paymentProcessor) {
        this.paymentProcessor = paymentProcessor;
    }

    public record ChargeRequest(String orderId, BigDecimal amount, boolean simulatePaymentFailure) {
    }

    @PostMapping("/charge")
    @Operation(summary = "Charge payment", description = "Processes a payment or simulates a rejection for compensation testing.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Payment approved"),
            @ApiResponse(responseCode = "422", description = "Payment failed")
    })
    public ResponseEntity<PaymentProcessor.PaymentRecord> charge(@RequestBody ChargeRequest request) {
        PaymentProcessor.PaymentRecord record = paymentProcessor.charge(
                request.orderId(),
                request.amount(),
                request.simulatePaymentFailure()
        );
        if ("FAILED".equals(record.status())) {
            log.warn("Pagamento recusado para o pedido {}: valor {}", request.orderId(), request.amount());
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(record);
        }
        log.info("Pagamento aprovado para o pedido {}: valor {}", request.orderId(), request.amount());
        return ResponseEntity.ok(record);
    }
}
