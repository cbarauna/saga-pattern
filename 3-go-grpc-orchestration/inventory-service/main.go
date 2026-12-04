package main

import (
	"log"
	"net"

	"saga-grpc-orchestration/inventory-service/domain"
	"saga-grpc-orchestration/inventory-service/infrastructure"
	"saga-grpc-orchestration/proto"

	"google.golang.org/grpc"
)

func main() {
	lis, err := net.Listen("tcp", ":50052")
	if err != nil {
		log.Fatalf("failed to listen on :50052: %v", err)
	}

	svc := domain.NewInventoryStockService()
	srv := grpc.NewServer()
	proto.RegisterInventoryServiceServer(srv, infrastructure.NewInventoryGRPCServer(svc))

	log.Println("inventory-service gRPC listening on :50052 (PS5 initial stock: 5)")
	if err := srv.Serve(lis); err != nil {
		log.Fatalf("failed to serve gRPC: %v", err)
	}
}
