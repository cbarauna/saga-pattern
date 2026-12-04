package application

import (
	"testing"

	"saga-go-rabbitmq/shared"
)

type spyPublisher struct {
	routingKey string
	event      shared.SagaEvent
}

func (s *spyPublisher) Publish(routingKey string, event shared.SagaEvent) error {
	s.routingKey = routingKey
	s.event = event
	return nil
}

func TestPendingRiskOnlyContinuesAfterWebhook(t *testing.T) {
	publisher := &spyPublisher{}
	handler := NewRiskEventHandler(publisher)
	event := shared.SagaEvent{OrderID: "ord-1", ProductID: "PS5", Quantity: 1, SimulateRiskPending: true}

	handler.HandleEvent(shared.RoutingInventoryReserved, event)
	if publisher.routingKey != shared.RoutingRiskPending {
		t.Fatalf("expected risk.pending, got %s", publisher.routingKey)
	}

	_, err := handler.Complete(WebhookRequest{OrderID: "ord-1", Approved: true})
	if err != nil || publisher.routingKey != shared.RoutingRiskApproved {
		t.Fatalf("expected webhook to publish risk.approved, key=%s err=%v", publisher.routingKey, err)
	}
}

func TestImmediateRiskRejection(t *testing.T) {
	publisher := &spyPublisher{}
	handler := NewRiskEventHandler(publisher)
	event := shared.SagaEvent{OrderID: "ord-2", SimulateRiskRejection: true}

	handler.HandleEvent(shared.RoutingInventoryReserved, event)
	if publisher.routingKey != shared.RoutingRiskRejected {
		t.Fatalf("expected risk.rejected, got %s", publisher.routingKey)
	}
}
