package domain

import "testing"

func TestOrderLifecycle(t *testing.T) {
	repo := NewInMemoryOrderRepository()

	order, err := NewOrder("ord-go-grpc-001", "PS5", 1, 3500.00)
	if err != nil {
		t.Fatalf("expected no error, got %v", err)
	}
	if order.Status != StatusPending {
		t.Fatalf("expected PENDING, got %s", order.Status)
	}

	repo.Save(order)

	order.Confirm()
	repo.Save(order)

	found, err := repo.FindByID("ord-go-grpc-001")
	if err != nil {
		t.Fatalf("expected order to be found, got %v", err)
	}
	if found.Status != StatusConfirmed {
		t.Fatalf("expected CONFIRMED, got %s", found.Status)
	}

	found.Cancel()
	repo.Save(found)

	cancelled, _ := repo.FindByID("ord-go-grpc-001")
	if cancelled.Status != StatusCancelled {
		t.Fatalf("expected CANCELLED, got %s", cancelled.Status)
	}
}

func TestInvalidOrder(t *testing.T) {
	if _, err := NewOrder("", "PS5", 1, 3500.00); err == nil {
		t.Fatal("expected error for empty orderId")
	}
	if _, err := NewOrder("ord-1", "PS5", 0, 3500.00); err == nil {
		t.Fatal("expected error for zero quantity")
	}
}
