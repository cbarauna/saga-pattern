package application

import (
	"log"

	"saga-go-rabbitmq/inventory-service/domain"
	"saga-go-rabbitmq/shared"
)

type InventoryEventHandler struct {
	service   *domain.InventoryStockService
	publisher shared.EventPublisher
}

func NewInventoryEventHandler(service *domain.InventoryStockService, publisher shared.EventPublisher) *InventoryEventHandler {
	return &InventoryEventHandler{service: service, publisher: publisher}
}

func (h *InventoryEventHandler) HandleEvent(routingKey string, event shared.SagaEvent) {
	switch routingKey {
	case shared.RoutingOrderCreated:
		remaining, err := h.service.Reserve(event.OrderID, event.ProductID, event.Quantity)
		if err != nil {
			log.Printf("[inventory-service] Reserve FAILED for orderId=%s: %v", event.OrderID, err)
			failed := event
			failed.Reason = err.Error()
			_ = h.publisher.Publish(shared.RoutingInventoryFailed, failed)
			return
		}
		log.Printf("[inventory-service] Reserved %d of %s for orderId=%s (available=%d)", event.Quantity, event.ProductID, event.OrderID, remaining)
		_ = h.publisher.Publish(shared.RoutingInventoryReserved, event)

	case shared.RoutingPaymentFailed, shared.RoutingRiskRejected:
		available := h.service.Release(event.OrderID, event.ProductID, event.Quantity)
		log.Printf("[inventory-service] Compensated stock for orderId=%s product=%s (available=%d)", event.OrderID, event.ProductID, available)
	}
}
