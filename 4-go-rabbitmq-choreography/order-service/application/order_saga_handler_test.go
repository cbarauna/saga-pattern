package application

import (
	"testing"

	"saga-go-rabbitmq/order-service/domain"
	"saga-go-rabbitmq/shared"
)

type spyPublisher struct {
	published []struct {
		key   string
		event shared.SagaEvent
	}
}

func (s *spyPublisher) Publish(routingKey string, event shared.SagaEvent) error {
	s.published = append(s.published, struct {
		key   string
		event shared.SagaEvent
	}{key: routingKey, event: event})
	return nil
}

func TestOrderSagaHandlerFlow(t *testing.T) {
	repo := domain.NewInMemoryOrderRepository()
	pub := &spyPublisher{}
	handler := NewOrderSagaHandler(repo, pub)

	order, err := handler.StartCheckout(CheckoutRequest{
		OrderID:   "ord-go-rmq-001",
		ProductID: "PS5",
		Quantity:  1,
		Amount:    3500.00,
	})
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if order.Status != domain.StatusPending {
		t.Fatalf("expected PENDING, got %s", order.Status)
	}
	if len(pub.published) != 1 || pub.published[0].key != shared.RoutingOrderCreated {
		t.Fatalf("expected order.created event, got %+v", pub.published)
	}

	handler.HandleEvent(shared.RoutingPaymentCompleted, shared.SagaEvent{OrderID: "ord-go-rmq-001"})
	updated, _ := handler.GetOrder("ord-go-rmq-001")
	if updated.Status != domain.StatusConfirmed {
		t.Fatalf("expected CONFIRMED, got %s", updated.Status)
	}

	_, _ = handler.StartCheckout(CheckoutRequest{
		OrderID:                "ord-go-rmq-002",
		ProductID:              "PS5",
		Quantity:               1,
		Amount:                 3500.00,
		SimulatePaymentFailure: true,
	})
	handler.HandleEvent(shared.RoutingPaymentFailed, shared.SagaEvent{OrderID: "ord-go-rmq-002", Reason: "Simulated payment failure"})
	failedOrder, _ := handler.GetOrder("ord-go-rmq-002")
	if failedOrder.Status != domain.StatusCancelled {
		t.Fatalf("expected CANCELLED, got %s", failedOrder.Status)
	}
}
