package com.saga.rmq.payment.infrastructure;

import com.saga.rmq.payment.application.SagaEvent;
import com.saga.rmq.payment.domain.PaymentProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class PaymentEventListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventListener.class);

    private final PaymentProcessor paymentProcessor;
    private final RabbitTemplate rabbitTemplate;

    public PaymentEventListener(PaymentProcessor paymentProcessor, RabbitTemplate rabbitTemplate) {
        this.paymentProcessor = paymentProcessor;
        this.rabbitTemplate = rabbitTemplate;
    }

    @RabbitListener(queues = RabbitMQConfig.RISK_APPROVED_QUEUE)
    public void onRiskApproved(SagaEvent event) {
        PaymentProcessor.PaymentRecord record = paymentProcessor.charge(
                event.orderId(),
                event.amount(),
                event.simulatePaymentFailure()
        );

        if ("FAILED".equals(record.status())) {
            log.warn("Payment FAILED for orderId={}", event.orderId());
            SagaEvent failed = new SagaEvent(
                    event.orderId(),
                    event.productId(),
                    event.quantity(),
                    event.amount(),
                    true,
                    event.simulateRiskPending(),
                    event.simulateRiskRejection(),
                    "Simulated payment failure"
            );
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, "payment.failed", failed);
        } else {
            log.info("Payment COMPLETED for orderId={}", event.orderId());
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, "payment.completed", event);
        }
    }
}
