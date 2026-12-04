package infrastructure

import (
	"context"
	"log"

	"saga-grpc-orchestration/order-service/domain"
	"saga-grpc-orchestration/proto"

	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"
)

type OrderGRPCServer struct {
	proto.UnimplementedOrderServiceServer
	repo domain.OrderRepository
}

func NewOrderGRPCServer(repo domain.OrderRepository) *OrderGRPCServer {
	return &OrderGRPCServer{repo: repo}
}

func (s *OrderGRPCServer) CreateOrder(ctx context.Context, req *proto.CreateOrderRequest) (*proto.OrderResponse, error) {
	order, err := domain.NewOrder(req.OrderId, req.ProductId, req.Quantity, req.Amount)
	if err != nil {
		return nil, status.Errorf(codes.InvalidArgument, "invalid order: %v", err)
	}
	s.repo.Save(order)
	log.Printf("[order-service] Created order %s with status %s", order.OrderID, order.Status)
	return &proto.OrderResponse{
		OrderId: order.OrderID,
		Status:  string(order.Status),
		Message: "Order created in PENDING status",
	}, nil
}

func (s *OrderGRPCServer) ConfirmOrder(ctx context.Context, req *proto.OrderIdRequest) (*proto.OrderResponse, error) {
	order, err := s.repo.FindByID(req.OrderId)
	if err != nil {
		return nil, status.Errorf(codes.NotFound, "order %s not found", req.OrderId)
	}
	order.Confirm()
	s.repo.Save(order)
	log.Printf("[order-service] Confirmed order %s", order.OrderID)
	return &proto.OrderResponse{
		OrderId: order.OrderID,
		Status:  string(order.Status),
		Message: "Order confirmed",
	}, nil
}

func (s *OrderGRPCServer) CancelOrder(ctx context.Context, req *proto.OrderIdRequest) (*proto.OrderResponse, error) {
	order, err := s.repo.FindByID(req.OrderId)
	if err != nil {
		return nil, status.Errorf(codes.NotFound, "order %s not found", req.OrderId)
	}
	order.Cancel()
	s.repo.Save(order)
	log.Printf("[order-service] Cancelled order %s (compensation)", order.OrderID)
	return &proto.OrderResponse{
		OrderId: order.OrderID,
		Status:  string(order.Status),
		Message: "Order cancelled",
	}, nil
}
