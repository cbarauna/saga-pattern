package main

import (
	"log"
	"net"

	"saga-grpc-orchestration/payment-service/domain"
	"saga-grpc-orchestration/payment-service/infrastructure"
	"saga-grpc-orchestration/proto"

	"google.golang.org/grpc"
)

func main() {
	lis, err := net.Listen("tcp", ":50053")
	if err != nil {
		log.Fatalf("failed to listen on :50053: %v", err)
	}

	processor := domain.NewPaymentProcessor()
	srv := grpc.NewServer()
	proto.RegisterPaymentServiceServer(srv, infrastructure.NewPaymentGRPCServer(processor))

	log.Println("payment-service gRPC listening on :50053")
	if err := srv.Serve(lis); err != nil {
		log.Fatalf("failed to serve gRPC: %v", err)
	}
}
