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

    /**
     * {@code paymentAttemptId}: chave de idempotência da tentativa (opcional; sem ela vale o orderId).
     * {@code simulateTransientFailures}: quantas chamadas da tentativa respondem 503 antes
     * de processar; serve para exercitar o retry do orquestrador. Opcional.
     */
    public record ChargeRequest(String orderId, String paymentAttemptId, BigDecimal amount,
                                boolean simulatePaymentFailure, Integer simulateTransientFailures) {
    }

    @PostMapping("/charge")
    @Operation(summary = "Charge payment",
            description = "Processes a payment or simulates a rejection for compensation testing. "
                    + "Idempotent per paymentAttemptId (or orderId): a repeated call returns the first result without charging again.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Payment approved"),
            @ApiResponse(responseCode = "422", description = "Payment failed"),
            @ApiResponse(responseCode = "503", description = "Simulated temporary unavailability")
    })
    public ResponseEntity<PaymentProcessor.PaymentRecord> charge(@RequestBody ChargeRequest request) {
        int transientFailures = request.simulateTransientFailures() == null ? 0 : request.simulateTransientFailures();
        if (paymentProcessor.shouldFailTransiently(request.orderId(), request.paymentAttemptId(), transientFailures)) {
            log.warn("Indisponibilidade simulada na cobrança do pedido {}", request.orderId());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        PaymentProcessor.ChargeResult result = paymentProcessor.charge(
                request.orderId(),
                request.paymentAttemptId(),
                request.amount(),
                request.simulatePaymentFailure()
        );
        PaymentProcessor.PaymentRecord record = result.record();
        if (result.replayed()) {
            log.info("Cobrança repetida para o pedido {} (tentativa {}); devolvendo o resultado anterior ({})",
                    request.orderId(), record.paymentAttemptId(), record.status());
        }
        if ("FAILED".equals(record.status())) {
            if (!result.replayed()) {
                log.warn("Pagamento recusado para o pedido {} (tentativa {}): valor {}",
                        request.orderId(), record.paymentAttemptId(), request.amount());
            }
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(record);
        }
        if (!result.replayed()) {
            log.info("Pagamento aprovado para o pedido {} (tentativa {}): valor {}",
                    request.orderId(), record.paymentAttemptId(), request.amount());
        }
        return ResponseEntity.ok(record);
    }
}
