package application

import (
	"testing"

	"saga-go-rabbitmq/payment-service/domain"
	"saga-go-rabbitmq/shared"
)

type spyPublisher struct {
	events []struct {
		key   string
		event shared.SagaEvent
	}
}

func (s *spyPublisher) Publish(routingKey string, event shared.SagaEvent) error {
	s.events = append(s.events, struct {
		key   string
		event shared.SagaEvent
	}{key: routingKey, event: event})
	return nil
}

func TestPaymentEventHandler(t *testing.T) {
	processor := domain.NewPaymentProcessor()
	pub := &spyPublisher{}
	handler := NewPaymentEventHandler(processor, pub)

	handler.HandleEvent(shared.RoutingRiskApproved, shared.SagaEvent{
		OrderID:                "ord-1",
		Amount:                 3500.00,
		SimulatePaymentFailure: false,
	})
	if len(pub.events) != 1 || pub.events[0].key != shared.RoutingPaymentCompleted {
		t.Fatalf("expected payment.completed, got %+v", pub.events)
	}

	handler.HandleEvent(shared.RoutingRiskApproved, shared.SagaEvent{
		OrderID:                "ord-2",
		Amount:                 3500.00,
		SimulatePaymentFailure: true,
	})
	if len(pub.events) != 2 || pub.events[1].key != shared.RoutingPaymentFailed {
		t.Fatalf("expected payment.failed, got %+v", pub.events)
	}
}
