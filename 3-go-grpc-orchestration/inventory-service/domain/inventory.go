package domain

import (
	"errors"
	"sync"
)

var (
	ErrProductNotFound   = errors.New("product not found")
	ErrInsufficientStock = errors.New("insufficient stock")
	ErrInvalidQuantity   = errors.New("quantity must be greater than zero")
)

type InventoryStockService struct {
	mu           sync.RWMutex
	stock        map[string]int32
	reservations map[string]int32
}

func NewInventoryStockService() *InventoryStockService {
	return &InventoryStockService{
		stock: map[string]int32{
			"PS5": 5,
		},
		reservations: make(map[string]int32),
	}
}

func (s *InventoryStockService) Reserve(orderID, productID string, quantity int32) (int32, error) {
	if quantity <= 0 {
		return 0, ErrInvalidQuantity
	}

	s.mu.Lock()
	defer s.mu.Unlock()

	available, ok := s.stock[productID]
	if !ok {
		return 0, ErrProductNotFound
	}
	if available < quantity {
		return available, ErrInsufficientStock
	}

	remaining := available - quantity
	s.stock[productID] = remaining
	s.reservations[orderID] = quantity
	return remaining, nil
}

func (s *InventoryStockService) Release(orderID, productID string, quantity int32) int32 {
	s.mu.Lock()
	defer s.mu.Unlock()

	reserved, ok := s.reservations[orderID]
	if !ok {
		return s.stock[productID]
	}

	qtyToRelease := reserved
	if quantity > 0 && quantity < reserved {
		qtyToRelease = quantity
	}

	delete(s.reservations, orderID)
	s.stock[productID] += qtyToRelease
	return s.stock[productID]
}

func (s *InventoryStockService) AvailableStock(productID string) int32 {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.stock[productID]
}
