package com.saga.camel.payment.infrastructure;

import com.saga.camel.payment.domain.PaymentProcessor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/payments")
@Tag(name = "Payments", description = "Payment processing after risk approval")
public class PaymentController {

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
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(record);
        }
        return ResponseEntity.ok(record);
    }
}
