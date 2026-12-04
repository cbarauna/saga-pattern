package domain

import "testing"

func TestChargePayment(t *testing.T) {
	processor := NewPaymentProcessor()

	rec, ok := processor.Charge("ord-1", 3500.00, false)
	if !ok || rec.Status != PaymentApproved {
		t.Fatalf("expected APPROVED payment, got status=%s ok=%v", rec.Status, ok)
	}

	failedRec, failedOK := processor.Charge("ord-2", 3500.00, true)
	if failedOK || failedRec.Status != PaymentFailed {
		t.Fatalf("expected FAILED payment, got status=%s ok=%v", failedRec.Status, failedOK)
	}
}
