package main

import (
	"log"
	"net"

	"saga-grpc-orchestration/order-service/domain"
	"saga-grpc-orchestration/order-service/infrastructure"
	"saga-grpc-orchestration/proto"

	"google.golang.org/grpc"
)

func main() {
	lis, err := net.Listen("tcp", ":50051")
	if err != nil {
		log.Fatalf("failed to listen on :50051: %v", err)
	}

	repo := domain.NewInMemoryOrderRepository()
	srv := grpc.NewServer()
	proto.RegisterOrderServiceServer(srv, infrastructure.NewOrderGRPCServer(repo))

	log.Println("order-service gRPC listening on :50051")
	if err := srv.Serve(lis); err != nil {
		log.Fatalf("failed to serve gRPC: %v", err)
	}
}
