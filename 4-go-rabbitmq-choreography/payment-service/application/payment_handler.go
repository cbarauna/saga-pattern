package application

import (
	"log"

	"saga-go-rabbitmq/payment-service/domain"
	"saga-go-rabbitmq/shared"
)

type PaymentEventHandler struct {
	processor *domain.PaymentProcessor
	publisher shared.EventPublisher
}

func NewPaymentEventHandler(processor *domain.PaymentProcessor, publisher shared.EventPublisher) *PaymentEventHandler {
	return &PaymentEventHandler{processor: processor, publisher: publisher}
}

func (h *PaymentEventHandler) HandleEvent(routingKey string, event shared.SagaEvent) {
	if routingKey != shared.RoutingRiskApproved {
		return
	}

	_, ok := h.processor.Charge(event.OrderID, event.Amount, event.SimulatePaymentFailure)
	if !ok {
		log.Printf("[payment-service] Payment FAILED for orderId=%s", event.OrderID)
		failed := event
		failed.Reason = "Simulated payment failure"
		_ = h.publisher.Publish(shared.RoutingPaymentFailed, failed)
		return
	}

	log.Printf("[payment-service] Payment COMPLETED for orderId=%s", event.OrderID)
	_ = h.publisher.Publish(shared.RoutingPaymentCompleted, event)
}
