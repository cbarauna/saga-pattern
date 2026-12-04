package infrastructure

import (
	"context"
	"log"

	"saga-grpc-orchestration/payment-service/domain"
	"saga-grpc-orchestration/proto"
)

type PaymentGRPCServer struct {
	proto.UnimplementedPaymentServiceServer
	processor *domain.PaymentProcessor
}

func NewPaymentGRPCServer(processor *domain.PaymentProcessor) *PaymentGRPCServer {
	return &PaymentGRPCServer{processor: processor}
}

func (s *PaymentGRPCServer) ChargePayment(ctx context.Context, req *proto.ChargePaymentRequest) (*proto.PaymentResponse, error) {
	rec, ok := s.processor.Charge(req.OrderId, req.Amount, req.SimulatePaymentFailure)
	if !ok {
		log.Printf("[payment-service] Payment FAILED for orderId=%s amount=%.2f", req.OrderId, req.Amount)
		return &proto.PaymentResponse{
			Success: false,
			Status:  string(rec.Status),
			Message: "Simulated payment failure",
		}, nil
	}

	log.Printf("[payment-service] Payment APPROVED for orderId=%s amount=%.2f", req.OrderId, req.Amount)
	return &proto.PaymentResponse{
		Success: true,
		Status:  string(rec.Status),
		Message: "Payment approved",
	}, nil
}
