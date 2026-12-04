package application

import (
	"errors"
	"log"
	"sync"

	"saga-go-rabbitmq/shared"
)

var ErrPendingRiskNotFound = errors.New("pending risk analysis not found")

type WebhookRequest struct {
	OrderID  string `json:"orderId"`
	Approved bool   `json:"approved"`
	Reason   string `json:"reason"`
}

type RiskEventHandler struct {
	publisher shared.EventPublisher
	mu        sync.Mutex
	pending   map[string]shared.SagaEvent
}

func NewRiskEventHandler(publisher shared.EventPublisher) *RiskEventHandler {
	return &RiskEventHandler{
		publisher: publisher,
		pending:   make(map[string]shared.SagaEvent),
	}
}

func (h *RiskEventHandler) HandleEvent(routingKey string, event shared.SagaEvent) {
	if routingKey != shared.RoutingInventoryReserved {
		return
	}

	if event.SimulateRiskPending {
		h.mu.Lock()
		h.pending[event.OrderID] = event
		h.mu.Unlock()
		event.Reason = "Waiting for bureau webhook"
		_ = h.publisher.Publish(shared.RoutingRiskPending, event)
		log.Printf("[risk-service] Risk PENDING for orderId=%s", event.OrderID)
		return
	}

	if event.SimulateRiskRejection {
		event.Reason = "Risk policy rejected the order"
		_ = h.publisher.Publish(shared.RoutingRiskRejected, event)
		log.Printf("[risk-service] Risk REJECTED for orderId=%s", event.OrderID)
		return
	}

	_ = h.publisher.Publish(shared.RoutingRiskApproved, event)
	log.Printf("[risk-service] Risk APPROVED for orderId=%s", event.OrderID)
}

func (h *RiskEventHandler) Complete(request WebhookRequest) (shared.SagaEvent, error) {
	h.mu.Lock()
	defer h.mu.Unlock()
	event, ok := h.pending[request.OrderID]
	if !ok {
		return shared.SagaEvent{}, ErrPendingRiskNotFound
	}

	event.Reason = request.Reason
	routingKey := shared.RoutingRiskRejected
	if request.Approved {
		routingKey = shared.RoutingRiskApproved
	}
	if err := h.publisher.Publish(routingKey, event); err != nil {
		return shared.SagaEvent{}, err
	}
	delete(h.pending, request.OrderID)
	return event, nil
}
