package domain

import "testing"

func TestInventoryReserveAndRelease(t *testing.T) {
	svc := NewInventoryStockService()

	remaining, err := svc.Reserve("ord-1", "PS5", 2)
	if err != nil || remaining != 3 {
		t.Fatalf("expected remaining=3, got %d (err=%v)", remaining, err)
	}

	restored := svc.Release("ord-1", "PS5", 2)
	if restored != 5 {
		t.Fatalf("expected restored=5, got %d", restored)
	}
}
