package application

import (
	"testing"

	"saga-go-rabbitmq/inventory-service/domain"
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

func TestInventoryEventHandlerReserveAndCompensate(t *testing.T) {
	svc := domain.NewInventoryStockService()
	pub := &spyPublisher{}
	handler := NewInventoryEventHandler(svc, pub)

	handler.HandleEvent(shared.RoutingOrderCreated, shared.SagaEvent{
		OrderID:   "ord-1",
		ProductID: "PS5",
		Quantity:  2,
	})

	if len(pub.events) != 1 || pub.events[0].key != shared.RoutingInventoryReserved {
		t.Fatalf("expected inventory.reserved, got %+v", pub.events)
	}
	if svc.AvailableStock("PS5") != 3 {
		t.Fatalf("expected stock=3, got %d", svc.AvailableStock("PS5"))
	}

	handler.HandleEvent(shared.RoutingPaymentFailed, shared.SagaEvent{
		OrderID:   "ord-1",
		ProductID: "PS5",
		Quantity:  2,
		Reason:    "Simulated payment failure",
	})
	if svc.AvailableStock("PS5") != 5 {
		t.Fatalf("expected compensated stock=5, got %d", svc.AvailableStock("PS5"))
	}
}

func TestInventoryEventHandlerInsufficientStock(t *testing.T) {
	svc := domain.NewInventoryStockService()
	pub := &spyPublisher{}
	handler := NewInventoryEventHandler(svc, pub)

	handler.HandleEvent(shared.RoutingOrderCreated, shared.SagaEvent{
		OrderID:   "ord-2",
		ProductID: "PS5",
		Quantity:  99,
	})

	if len(pub.events) != 1 || pub.events[0].key != shared.RoutingInventoryFailed {
		t.Fatalf("expected inventory.failed, got %+v", pub.events)
	}
}
