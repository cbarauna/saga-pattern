package domain

import "testing"

func TestReserveAndReleaseStock(t *testing.T) {
	svc := NewInventoryStockService()

	if got := svc.AvailableStock("PS5"); got != 5 {
		t.Fatalf("expected initial PS5 stock 5, got %d", got)
	}

	remaining, err := svc.Reserve("ord-1", "PS5", 2)
	if err != nil {
		t.Fatalf("expected reserve to succeed, got %v", err)
	}
	if remaining != 3 {
		t.Fatalf("expected remaining stock 3, got %d", remaining)
	}

	restored := svc.Release("ord-1", "PS5", 2)
	if restored != 5 {
		t.Fatalf("expected restored stock 5, got %d", restored)
	}
}

func TestInsufficientStock(t *testing.T) {
	svc := NewInventoryStockService()

	remaining, err := svc.Reserve("ord-2", "PS5", 10)
	if err != ErrInsufficientStock {
		t.Fatalf("expected ErrInsufficientStock, got %v", err)
	}
	if remaining != 5 {
		t.Fatalf("expected remaining 5, got %d", remaining)
	}
}
