package domain

import "testing"

func TestPendingAnalysisWaitsForWebhook(t *testing.T) {
	service := NewRiskAnalysisService()
	result := service.Analyze(AnalysisRequest{
		OrderID: "ord-1", Amount: 3500, SimulateRiskPending: true, CallbackURL: "http://callback",
	})

	if result.Status != "PENDING" {
		t.Fatalf("expected PENDING, got %s", result.Status)
	}
	pending, ok := service.FindPending("ord-1")
	if !ok || pending.CallbackURL != "http://callback" {
		t.Fatalf("expected pending callback, got %+v ok=%v", pending, ok)
	}
}

func TestImmediateRiskRejection(t *testing.T) {
	service := NewRiskAnalysisService()
	result := service.Analyze(AnalysisRequest{
		OrderID: "ord-2", Amount: 3500, SimulateRiskRejection: true,
	})
	if result.Status != "REJECTED" {
		t.Fatalf("expected REJECTED, got %s", result.Status)
	}
}
