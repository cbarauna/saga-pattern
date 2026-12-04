package domain

import "testing"

func TestOrderStatusTransitions(t *testing.T) {
	repo := NewInMemoryOrderRepository()

	order, err := NewOrder("ord-go-rmq-001", "PS5", 1, 3500.00)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if order.Status != StatusPending {
		t.Fatalf("expected PENDING, got %s", order.Status)
	}

	repo.Save(order)

	order.Confirm()
	repo.Save(order)
	found, _ := repo.FindByID("ord-go-rmq-001")
	if found.Status != StatusConfirmed {
		t.Fatalf("expected CONFIRMED, got %s", found.Status)
	}

	found.Cancel()
	repo.Save(found)
	cancelled, _ := repo.FindByID("ord-go-rmq-001")
	if cancelled.Status != StatusCancelled {
		t.Fatalf("expected CANCELLED, got %s", cancelled.Status)
	}
}
