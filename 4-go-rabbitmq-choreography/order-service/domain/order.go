package domain

import (
	"errors"
	"sync"
)

type OrderStatus string

const (
	StatusPending      OrderStatus = "PENDING"
	StatusAwaitingRisk OrderStatus = "AWAITING_RISK"
	StatusConfirmed    OrderStatus = "CONFIRMED"
	StatusCancelled    OrderStatus = "CANCELLED"
)

var (
	ErrOrderNotFound = errors.New("order not found")
	ErrInvalidOrder  = errors.New("invalid order parameters")
)

type Order struct {
	OrderID   string      `json:"orderId"`
	ProductID string      `json:"productId"`
	Quantity  int32       `json:"quantity"`
	Amount    float64     `json:"amount"`
	Status    OrderStatus `json:"status"`
}

func NewOrder(orderID, productID string, quantity int32, amount float64) (*Order, error) {
	if orderID == "" || productID == "" || quantity <= 0 || amount <= 0 {
		return nil, ErrInvalidOrder
	}
	return &Order{
		OrderID:   orderID,
		ProductID: productID,
		Quantity:  quantity,
		Amount:    amount,
		Status:    StatusPending,
	}, nil
}

func (o *Order) Confirm() {
	o.Status = StatusConfirmed
}

func (o *Order) AwaitRisk() {
	o.Status = StatusAwaitingRisk
}

func (o *Order) Cancel() {
	o.Status = StatusCancelled
}

type OrderRepository interface {
	Save(order *Order)
	FindByID(orderID string) (*Order, error)
}

type InMemoryOrderRepository struct {
	mu     sync.RWMutex
	orders map[string]*Order
}

func NewInMemoryOrderRepository() *InMemoryOrderRepository {
	return &InMemoryOrderRepository{
		orders: make(map[string]*Order),
	}
}

func (r *InMemoryOrderRepository) Save(order *Order) {
	r.mu.Lock()
	defer r.mu.Unlock()
	copied := *order
	r.orders[order.OrderID] = &copied
}

func (r *InMemoryOrderRepository) FindByID(orderID string) (*Order, error) {
	r.mu.RLock()
	defer r.mu.RUnlock()
	order, ok := r.orders[orderID]
	if !ok {
		return nil, ErrOrderNotFound
	}
	copied := *order
	return &copied, nil
}
