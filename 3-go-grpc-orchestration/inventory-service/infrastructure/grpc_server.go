package infrastructure

import (
	"context"
	"log"

	"saga-grpc-orchestration/inventory-service/domain"
	"saga-grpc-orchestration/proto"
)

type InventoryGRPCServer struct {
	proto.UnimplementedInventoryServiceServer
	service *domain.InventoryStockService
}

func NewInventoryGRPCServer(service *domain.InventoryStockService) *InventoryGRPCServer {
	return &InventoryGRPCServer{service: service}
}

func (s *InventoryGRPCServer) ReserveStock(ctx context.Context, req *proto.InventoryRequest) (*proto.InventoryResponse, error) {
	remaining, err := s.service.Reserve(req.OrderId, req.ProductId, req.Quantity)
	if err != nil {
		log.Printf("[inventory-service] Reserve FAILED for orderId=%s product=%s qty=%d: %v", req.OrderId, req.ProductId, req.Quantity, err)
		return &proto.InventoryResponse{
			Success:        false,
			AvailableStock: remaining,
			Message:        err.Error(),
		}, nil
	}
	log.Printf("[inventory-service] Reserved %d of %s for orderId=%s (available=%d)", req.Quantity, req.ProductId, req.OrderId, remaining)
	return &proto.InventoryResponse{
		Success:        true,
		AvailableStock: remaining,
		Message:        "Stock reserved",
	}, nil
}

func (s *InventoryGRPCServer) ReleaseStock(ctx context.Context, req *proto.InventoryRequest) (*proto.InventoryResponse, error) {
	available := s.service.Release(req.OrderId, req.ProductId, req.Quantity)
	log.Printf("[inventory-service] Released stock for orderId=%s product=%s (available=%d)", req.OrderId, req.ProductId, available)
	return &proto.InventoryResponse{
		Success:        true,
		AvailableStock: available,
		Message:        "Stock released",
	}, nil
}
