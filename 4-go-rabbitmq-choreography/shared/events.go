package shared

const (
	ExchangeName = "go.saga.checkout.exchange"

	RoutingOrderCreated      = "order.created"
	RoutingInventoryReserved = "inventory.reserved"
	RoutingInventoryFailed   = "inventory.failed"
	RoutingRiskPending       = "risk.pending"
	RoutingRiskApproved      = "risk.approved"
	RoutingRiskRejected      = "risk.rejected"
	RoutingPaymentCompleted  = "payment.completed"
	RoutingPaymentFailed     = "payment.failed"
)

type SagaEvent struct {
	OrderID                string  `json:"orderId"`
	ProductID              string  `json:"productId"`
	Quantity               int32   `json:"quantity"`
	Amount                 float64 `json:"amount"`
	SimulatePaymentFailure bool    `json:"simulatePaymentFailure"`
	SimulateRiskPending    bool    `json:"simulateRiskPending"`
	SimulateRiskRejection  bool    `json:"simulateRiskRejection"`
	Reason                 string  `json:"reason,omitempty"`
}

type EventPublisher interface {
	Publish(routingKey string, event SagaEvent) error
}
