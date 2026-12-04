package domain

import "sync"

type PaymentStatus string

const (
	PaymentApproved PaymentStatus = "APPROVED"
	PaymentFailed   PaymentStatus = "FAILED"
)

type PaymentRecord struct {
	OrderID string        `json:"orderId"`
	Amount  float64       `json:"amount"`
	Status  PaymentStatus `json:"status"`
}

type PaymentProcessor struct {
	mu       sync.RWMutex
	payments map[string]PaymentRecord
}

func NewPaymentProcessor() *PaymentProcessor {
	return &PaymentProcessor{
		payments: make(map[string]PaymentRecord),
	}
}

func (p *PaymentProcessor) Charge(orderID string, amount float64, simulateFailure bool) (PaymentRecord, bool) {
	p.mu.Lock()
	defer p.mu.Unlock()

	if simulateFailure || amount <= 0 {
		rec := PaymentRecord{
			OrderID: orderID,
			Amount:  amount,
			Status:  PaymentFailed,
		}
		p.payments[orderID] = rec
		return rec, false
	}

	rec := PaymentRecord{
		OrderID: orderID,
		Amount:  amount,
		Status:  PaymentApproved,
	}
	p.payments[orderID] = rec
	return rec, true
}

func (p *PaymentProcessor) FindByOrderID(orderID string) (PaymentRecord, bool) {
	p.mu.RLock()
	defer p.mu.RUnlock()
	rec, ok := p.payments[orderID]
	return rec, ok
}
