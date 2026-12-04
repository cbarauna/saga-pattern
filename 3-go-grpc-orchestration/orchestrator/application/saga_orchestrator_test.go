package application

import (
	"context"
	"testing"

	"saga-grpc-orchestration/proto"

	"google.golang.org/grpc"
)

type stubOrderClient struct {
	created   bool
	confirmed bool
	cancelled bool
}

func (s *stubOrderClient) CreateOrder(ctx context.Context, in *proto.CreateOrderRequest, opts ...grpc.CallOption) (*proto.OrderResponse, error) {
	s.created = true
	return &proto.OrderResponse{OrderId: in.OrderId, Status: "PENDING"}, nil
}

func (s *stubOrderClient) ConfirmOrder(ctx context.Context, in *proto.OrderIdRequest, opts ...grpc.CallOption) (*proto.OrderResponse, error) {
	s.confirmed = true
	return &proto.OrderResponse{OrderId: in.OrderId, Status: "CONFIRMED"}, nil
}

func (s *stubOrderClient) CancelOrder(ctx context.Context, in *proto.OrderIdRequest, opts ...grpc.CallOption) (*proto.OrderResponse, error) {
	s.cancelled = true
	return &proto.OrderResponse{OrderId: in.OrderId, Status: "CANCELLED"}, nil
}

type stubInventoryClient struct {
	reserved bool
	released bool
}

func (s *stubInventoryClient) ReserveStock(ctx context.Context, in *proto.InventoryRequest, opts ...grpc.CallOption) (*proto.InventoryResponse, error) {
	s.reserved = true
	return &proto.InventoryResponse{Success: true, AvailableStock: 4}, nil
}

func (s *stubInventoryClient) ReleaseStock(ctx context.Context, in *proto.InventoryRequest, opts ...grpc.CallOption) (*proto.InventoryResponse, error) {
	s.released = true
	return &proto.InventoryResponse{Success: true, AvailableStock: 5}, nil
}

type stubPaymentClient struct{}

func (s *stubPaymentClient) ChargePayment(ctx context.Context, in *proto.ChargePaymentRequest, opts ...grpc.CallOption) (*proto.PaymentResponse, error) {
	if in.SimulatePaymentFailure {
		return &proto.PaymentResponse{Success: false, Status: "FAILED", Message: "Simulated payment failure"}, nil
	}
	return &proto.PaymentResponse{Success: true, Status: "APPROVED", Message: "Payment approved"}, nil
}

type stubRiskClient struct {
	status string
}

func (s *stubRiskClient) Analyze(ctx context.Context, request RiskAnalysisRequest) (RiskAnalysisResponse, error) {
	status := s.status
	if status == "" {
		status = "APPROVED"
	}
	return RiskAnalysisResponse{OrderID: request.OrderID, Status: status, Reason: "test risk result"}, nil
}

func TestExecuteCheckoutHappyPath(t *testing.T) {
	ord := &stubOrderClient{}
	inv := &stubInventoryClient{}
	pay := &stubPaymentClient{}

	orch := NewSagaOrchestrator(ord, inv, pay, &stubRiskClient{}, "http://callback")
	res, ok := orch.ExecuteCheckout(context.Background(), CheckoutRequest{
		OrderID:                "ord-go-grpc-001",
		ProductID:              "PS5",
		Quantity:               1,
		Amount:                 3500.00,
		SimulatePaymentFailure: false,
	})

	if !ok || res.Status != "CONFIRMED" {
		t.Fatalf("expected CONFIRMED, got %+v ok=%v", res, ok)
	}
	if !ord.created || !inv.reserved || !ord.confirmed || inv.released || ord.cancelled {
		t.Fatalf("unexpected step execution state: ord=%+v inv=%+v", ord, inv)
	}
}

func TestExecuteCheckoutPaymentFailureCompensation(t *testing.T) {
	ord := &stubOrderClient{}
	inv := &stubInventoryClient{}
	pay := &stubPaymentClient{}

	orch := NewSagaOrchestrator(ord, inv, pay, &stubRiskClient{}, "http://callback")
	res, ok := orch.ExecuteCheckout(context.Background(), CheckoutRequest{
		OrderID:                "ord-go-grpc-002",
		ProductID:              "PS5",
		Quantity:               1,
		Amount:                 3500.00,
		SimulatePaymentFailure: true,
	})

	if ok || res.Status != "CANCELLED" {
		t.Fatalf("expected CANCELLED, got %+v ok=%v", res, ok)
	}
	if !ord.created || !inv.reserved || !inv.released || !ord.cancelled || ord.confirmed {
		t.Fatalf("expected reverse compensation to run: ord=%+v inv=%+v", ord, inv)
	}
}

func TestExecuteCheckoutWaitsForRiskWebhook(t *testing.T) {
	ord := &stubOrderClient{}
	inv := &stubInventoryClient{}
	pay := &stubPaymentClient{}
	orch := NewSagaOrchestrator(ord, inv, pay, &stubRiskClient{status: "PENDING"}, "http://callback")

	res, ok := orch.ExecuteCheckout(context.Background(), CheckoutRequest{
		OrderID: "ord-go-grpc-pending", ProductID: "PS5", Quantity: 1, Amount: 3500,
		SimulateRiskPending: true,
	})
	if !ok || res.Status != "AWAITING_RISK" || ord.confirmed {
		t.Fatalf("expected AWAITING_RISK without confirmation, got %+v", res)
	}

	res, ok, err := orch.ResumeAfterRisk(context.Background(), RiskCallbackRequest{
		OrderID: "ord-go-grpc-pending", Approved: true,
	})
	if err != nil || !ok || res.Status != "CONFIRMED" || !ord.confirmed {
		t.Fatalf("expected webhook to resume checkout, got %+v ok=%v err=%v", res, ok, err)
	}
}
