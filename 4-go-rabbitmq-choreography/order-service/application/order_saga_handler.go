package application

import (
	"log"

	"saga-go-rabbitmq/order-service/domain"
	"saga-go-rabbitmq/shared"
)

type CheckoutRequest struct {
	OrderID                string  `json:"orderId"`
	ProductID              string  `json:"productId"`
	Quantity               int32   `json:"quantity"`
	Amount                 float64 `json:"amount"`
	SimulatePaymentFailure bool    `json:"simulatePaymentFailure"`
	SimulateRiskPending    bool    `json:"simulateRiskPending"`
	SimulateRiskRejection  bool    `json:"simulateRiskRejection"`
}

type OrderSagaHandler struct {
	repo      domain.OrderRepository
	publisher shared.EventPublisher
}

func NewOrderSagaHandler(repo domain.OrderRepository, publisher shared.EventPublisher) *OrderSagaHandler {
	return &OrderSagaHandler{repo: repo, publisher: publisher}
}

func (h *OrderSagaHandler) StartCheckout(req CheckoutRequest) (*domain.Order, error) {
	order, err := domain.NewOrder(req.OrderID, req.ProductID, req.Quantity, req.Amount)
	if err != nil {
		return nil, err
	}

	h.repo.Save(order)

	event := shared.SagaEvent{
		OrderID:                req.OrderID,
		ProductID:              req.ProductID,
		Quantity:               req.Quantity,
		Amount:                 req.Amount,
		SimulatePaymentFailure: req.SimulatePaymentFailure,
		SimulateRiskPending:    req.SimulateRiskPending,
		SimulateRiskRejection:  req.SimulateRiskRejection,
	}
	if err := h.publisher.Publish(shared.RoutingOrderCreated, event); err != nil {
		return nil, err
	}

	log.Printf("[order-service] Published %s for orderId=%s", shared.RoutingOrderCreated, req.OrderID)
	return order, nil
}

func (h *OrderSagaHandler) GetOrder(orderID string) (*domain.Order, error) {
	return h.repo.FindByID(orderID)
}

func (h *OrderSagaHandler) HandleEvent(routingKey string, event shared.SagaEvent) {
	order, err := h.repo.FindByID(event.OrderID)
	if err != nil {
		log.Printf("[order-service] Order %s not found for event %s", event.OrderID, routingKey)
		return
	}

	switch routingKey {
	case shared.RoutingRiskPending:
		order.AwaitRisk()
		h.repo.Save(order)
		log.Printf("[order-service] Order %s AWAITING_RISK until bureau webhook", event.OrderID)
	case shared.RoutingPaymentCompleted:
		order.Confirm()
		h.repo.Save(order)
		log.Printf("[order-service] Order %s CONFIRMED after %s", event.OrderID, routingKey)
	case shared.RoutingPaymentFailed, shared.RoutingInventoryFailed, shared.RoutingRiskRejected:
		order.Cancel()
		h.repo.Save(order)
		log.Printf("[order-service] Order %s CANCELLED after %s (reason: %s)", event.OrderID, routingKey, event.Reason)
	}
}
