package com.saga.camel.payment.infrastructure;

import com.saga.camel.payment.domain.PaymentProcessor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/payments")
public class PaymentController {

    private final PaymentProcessor paymentProcessor;

    public PaymentController(PaymentProcessor paymentProcessor) {
        this.paymentProcessor = paymentProcessor;
    }

    public record ChargeRequest(String orderId, BigDecimal amount, boolean simulatePaymentFailure) {
    }

    @PostMapping("/charge")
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
