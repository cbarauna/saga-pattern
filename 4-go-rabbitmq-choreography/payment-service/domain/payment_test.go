package domain

import "testing"

func TestPaymentCharge(t *testing.T) {
	p := NewPaymentProcessor()

	rec, ok := p.Charge("ord-1", 3500.00, false)
	if !ok || rec.Status != PaymentCompleted {
		t.Fatalf("expected COMPLETED, got status=%s ok=%v", rec.Status, ok)
	}

	failRec, failOK := p.Charge("ord-2", 3500.00, true)
	if failOK || failRec.Status != PaymentFailed {
		t.Fatalf("expected FAILED, got status=%s ok=%v", failRec.Status, failOK)
	}
}
